package dev.pschmitt.scrapps

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import androidx.core.content.ContextCompat
import com.scrcpy.remote.adb.AdbDeviceConnection
import com.scrcpy.remote.adb.AdbStreamChannel
import com.scrcpy.remote.data.DeviceRepository
import com.scrcpy.remote.data.SavedDevice
import com.scrcpy.remote.scrcpy.ScrcpySession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import rikka.shizuku.Shizuku
import java.io.File
import java.net.InetAddress
import java.net.NetworkInterface
import kotlin.coroutines.resume

/**
 * Installs and removes the app-drawer stubs, by the first route that works:
 *
 * 1. Shizuku, when it runs and grants Scrapps access: `pm install` as the shell user, no prompt.
 * 2. ADB to this phone itself, when one of the saved devices is this phone (paired Wireless
 *    Debugging): the same install as for a remote device, no prompt.
 * 3. Android's package installer, which asks the user to confirm every install.
 */
internal object StubInstaller {
    private const val TAG = "ScrappsStubs"
    private const val SHIZUKU_REQUEST = 4711

    data class Outcome(val ok: Boolean, val route: String, val message: String = "")

    fun isInstalled(context: Context, packageName: String): Boolean =
        runCatching { context.packageManager.getPackageInfo(packageName, 0) }.isSuccess

    suspend fun install(context: Context, apk: File): Outcome {
        if (shizukuUsable()) {
            return withContext(Dispatchers.IO) {
                val (code, output) = shizuku(arrayOf("pm", "install", "-r", "-S", apk.length().toString()), apk)
                Outcome(code == 0 && output.contains("Success"), "Shizuku", output.trim())
            }
        }
        selfDevice(context)?.let { device ->
            val outcome = withContext(Dispatchers.IO) {
                runCatching { adbInstall(context, device, apk) }
                    .onFailure { Log.w(TAG, "ADB install to this phone failed", it) }
                    .getOrNull()
            }
            if (outcome != null) return outcome
        }
        return packageInstaller(context, apk)
    }

    suspend fun uninstall(context: Context, packageName: String): Outcome {
        if (shizukuUsable()) {
            return withContext(Dispatchers.IO) {
                val (code, output) = shizuku(arrayOf("pm", "uninstall", packageName), null)
                Outcome(code == 0 && output.contains("Success"), "Shizuku", output.trim())
            }
        }
        selfDevice(context)?.let { device ->
            val outcome = withContext(Dispatchers.IO) {
                runCatching {
                    withAdb(context, device) { adb ->
                        val output = adb.runShellCommand("pm uninstall $packageName", 60_000L)
                        Outcome(output.contains("Success"), "ADB", output.trim())
                    }
                }.getOrNull()
            }
            if (outcome != null) return outcome
        }
        context.startActivity(
            Intent(Intent.ACTION_DELETE, Uri.parse("package:$packageName")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
        return Outcome(true, "package installer")
    }

    // --- Shizuku ---

    private suspend fun shizukuUsable(): Boolean {
        val running = runCatching { Shizuku.pingBinder() && !Shizuku.isPreV11() }.getOrDefault(false)
        if (!running) return false
        if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) return true
        // Denied with "don't ask again": use the other routes.
        if (Shizuku.shouldShowRequestPermissionRationale()) return false
        return suspendCancellableCoroutine { continuation ->
            val listener = object : Shizuku.OnRequestPermissionResultListener {
                override fun onRequestPermissionResult(requestCode: Int, grantResult: Int) {
                    if (requestCode != SHIZUKU_REQUEST) return
                    Shizuku.removeRequestPermissionResultListener(this)
                    if (continuation.isActive) continuation.resume(grantResult == PackageManager.PERMISSION_GRANTED)
                }
            }
            Shizuku.addRequestPermissionResultListener(listener)
            continuation.invokeOnCancellation { Shizuku.removeRequestPermissionResultListener(listener) }
            Shizuku.requestPermission(SHIZUKU_REQUEST)
        }
    }

    /**
     * Runs a command as Shizuku's user (shell or root). Shizuku 13 made newProcess private in
     * favour of user services, which would be a lot of machinery for two pm commands.
     */
    private fun shizuku(command: Array<String>, stdin: File?): Pair<Int, String> {
        val newProcess = Shizuku::class.java.getDeclaredMethod(
            "newProcess",
            Array<String>::class.java,
            Array<String>::class.java,
            String::class.java,
        ).apply { isAccessible = true }
        val process = newProcess.invoke(null, command, null, null) as Process
        process.outputStream.use { out -> stdin?.inputStream()?.use { it.copyTo(out) } }
        val output = process.inputStream.bufferedReader().readText() + process.errorStream.bufferedReader().readText()
        return process.waitFor() to output
    }

    // --- ADB to this phone ---

    /** A saved device whose address is one of this phone's own. */
    private suspend fun selfDevice(context: Context): SavedDevice? = withContext(Dispatchers.IO) {
        val own = runCatching {
            NetworkInterface.getNetworkInterfaces().toList()
                .flatMap { it.inetAddresses.toList() }
                .mapNotNull { it.hostAddress?.substringBefore('%') }
                .toSet()
        }.getOrDefault(emptySet()) + setOf("127.0.0.1", "::1")
        DeviceRepository.get(context).getDevices().firstOrNull { device ->
            device.host == "localhost" ||
                runCatching { InetAddress.getAllByName(device.host).any { it.hostAddress in own } }.getOrDefault(false)
        }
    }

    private fun adbInstall(context: Context, device: SavedDevice, apk: File): Outcome =
        withAdb(context, device) { adb ->
            val output = apk.inputStream().use { source ->
                ScrcpySession.installPackage(
                    openSync = { AdbStreamChannel(adb.openSync()) },
                    runShell = { command, timeout -> adb.runShellCommand(command, timeout) },
                    source = source,
                    size = apk.length(),
                )
            }
            Outcome(output.contains("Success"), "ADB", output.trim())
        }

    private fun <T> withAdb(context: Context, device: SavedDevice, block: (AdbDeviceConnection) -> T): T {
        val adb = AdbDeviceConnection.create(context)
        try {
            check(adb.connect(device.host, device.port)) { "No ADB connection to this phone" }
            return block(adb)
        } finally {
            runCatching { adb.disconnect() }
        }
    }

    // --- Package installer ---

    private suspend fun packageInstaller(context: Context, apk: File): Outcome {
        val route = "package installer"
        if (!context.packageManager.canRequestPackageInstalls()) {
            context.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
            return Outcome(false, route, "Allow Scrapps to install apps, then try again.")
        }
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            }
        }
        val sessionId = withContext(Dispatchers.IO) {
            val id = installer.createSession(params)
            installer.openSession(id).use { session ->
                session.openWrite("stub.apk", 0, apk.length()).use { out ->
                    apk.inputStream().use { it.copyTo(out) }
                    session.fsync(out)
                }
            }
            id
        }
        val action = "${context.packageName}.STUB_INSTALL.$sessionId"
        return suspendCancellableCoroutine { continuation ->
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(receiverContext: Context, intent: Intent) {
                    val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
                    if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
                        @Suppress("DEPRECATION")
                        val confirm = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
                        confirm?.let { context.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                        return
                    }
                    runCatching { context.unregisterReceiver(this) }
                    val message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE).orEmpty()
                    if (continuation.isActive) {
                        continuation.resume(Outcome(status == PackageInstaller.STATUS_SUCCESS, route, message))
                    }
                }
            }
            ContextCompat.registerReceiver(context, receiver, IntentFilter(action), ContextCompat.RECEIVER_NOT_EXPORTED)
            continuation.invokeOnCancellation { runCatching { context.unregisterReceiver(receiver) } }
            val callback = PendingIntent.getBroadcast(
                context,
                sessionId,
                Intent(action).setPackage(context.packageName),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
            )
            installer.openSession(sessionId).use { it.commit(callback.intentSender) }
        }
    }
}
