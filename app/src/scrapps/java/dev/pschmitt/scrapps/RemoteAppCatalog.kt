package dev.pschmitt.scrapps

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import com.scrcpy.remote.adb.AdbDeviceConnection
import com.scrcpy.remote.adb.AdbStreamChannel
import com.scrcpy.remote.scrcpy.ScrcpyOptions
import com.scrcpy.remote.scrcpy.ScrcpyServerVersion
import com.scrcpy.remote.scrcpy.ServerDeployment
import org.json.JSONObject
import java.io.IOException
import java.net.SocketTimeoutException
import java.security.MessageDigest

/** A launchable app on a remote device. */
internal data class RemoteApp(
    val packageName: String,
    val activity: String,
    val label: String,
    /** True when [icon] holds an adaptive icon's full layers, to be masked by the launcher. */
    val adaptive: Boolean,
    val icon: Bitmap?,
)

/**
 * Reads a remote device's launchable apps, with labels and icons.
 *
 * Runs the bundled helper (the `:helper` module) with `app_process` beside the scrcpy server it
 * borrows a PackageManager from; see helper/README.md. Uses its own short ADB connection, so it
 * works without a mirroring session.
 */
internal object RemoteAppCatalog {
    private const val HELPER_ASSET = "scrapps-helper.apk"
    private const val HELPER_REMOTE = "/data/local/tmp/scrapps-helper.apk"
    private const val HELPER_CLASS = "dev.pschmitt.scrapps.helper.Apps"
    private const val LIST_TIMEOUT_MS = 90_000L

    @Throws(IOException::class)
    fun fetch(
        context: Context,
        host: String,
        port: Int,
        server: ScrcpyServerVersion,
        iconPx: Int,
        onUserAuthorisation: () -> Unit = {},
    ): List<RemoteApp> {
        val adb = AdbDeviceConnection.create(context)
        try {
            adb.setUserAuthorisationListener { onUserAuthorisation() }
            if (!adb.connect(host, port)) throw SocketTimeoutException("The device did not finish the ADB handshake.")
            fun sync() = AdbStreamChannel(adb.openSync())
            val serverBytes = context.assets.open(server.assetName).use { it.readBytes() }
            ServerDeployment(server.remotePath, server.sha256).ensureDeployed(serverBytes, ::sync)
            val helperBytes = context.assets.open(HELPER_ASSET).use { it.readBytes() }
            ServerDeployment(HELPER_REMOTE, sha256(helperBytes)).ensureDeployed(helperBytes, ::sync)
            val classpath = "${server.remotePath}:$HELPER_REMOTE"
            val command = "CLASSPATH=${ScrcpyOptions.shellQuote(classpath)} app_process / $HELPER_CLASS $iconPx"
            return parse(adb.runShellCommand(command, LIST_TIMEOUT_MS))
        } finally {
            runCatching { adb.disconnect() }
        }
    }

    internal fun parse(output: String): List<RemoteApp> =
        output.lineSequence()
            .map(String::trim)
            .filter { it.startsWith("{") }
            .mapNotNull { line -> runCatching { JSONObject(line) }.getOrNull() }
            .mapNotNull { json ->
                val packageName = json.optString("package").takeIf(ScrappsLaunch::isPackageName)
                    ?: return@mapNotNull null
                val icon = json.optString("icon").takeIf { it.isNotEmpty() }?.let { encoded ->
                    runCatching {
                        val bytes = Base64.decode(encoded, Base64.DEFAULT)
                        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                    }.getOrNull()
                }
                RemoteApp(
                    packageName = packageName,
                    activity = json.optString("activity"),
                    label = json.optString("label").ifBlank { packageName },
                    adaptive = json.optBoolean("adaptive"),
                    icon = icon,
                )
            }
            // One entry per package: a package with several launcher activities opens the same
            // way through scrcpy's start_app.
            .distinctBy { it.packageName }
            .sortedBy { it.label.lowercase() }
            .toList()

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it.toInt() and 255) }
}
