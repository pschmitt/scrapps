package dev.pschmitt.scrapps

import android.content.Context
import android.content.Intent
import android.os.Build
import android.view.WindowManager
import com.scrcpy.remote.data.MirrorSettings
import com.scrcpy.remote.data.SettingsValidation
import com.scrcpy.remote.data.VirtualDisplaySpec
import com.scrcpy.remote.ui.MirrorActivity

/**
 * Opens one remote app in a session of its own: a fresh virtual display on the remote device,
 * sized like this phone's screen, with the app started on it.
 *
 * The start app travels as an extra on [MirrorActivity]'s intent. That activity is not exported,
 * so only this app can set it; [AppShortcutActivity] checks a shortcut's nonce before passing one
 * on, as upstream's own device shortcuts do.
 */
internal object ScrappsLaunch {
    const val EXTRA_START_APP = "dev.pschmitt.scrapps.START_APP"

    private val PACKAGE = Regex("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z0-9_]+)+")

    fun isPackageName(value: String?): Boolean = value != null && PACKAGE.matches(value)

    fun startApp(intent: Intent?): String? =
        intent?.getStringExtra(EXTRA_START_APP)?.takeIf(::isPackageName)

    fun mirrorIntent(context: Context, host: String, port: Int, deviceId: String?, app: String): Intent =
        MirrorActivity.newIntent(context, host, port, deviceId = deviceId)
            .putExtra(EXTRA_START_APP, app)

    /** The settings for a session [intent] asks to run one app in; unchanged for any other. */
    fun applyTo(context: Context, intent: Intent?, settings: MirrorSettings): MirrorSettings {
        val app = startApp(intent) ?: return settings
        // A device that already mirrors a virtual display keeps its own size for it.
        val display = settings.virtualDisplay ?: localDisplaySpec(context)
        // Stream the display at its own size: a phone-sized display scaled down to the default
        // 1600 px makes small text blurry.
        val longSide = display.substringBefore('/').split('x').mapNotNull(String::toIntOrNull).maxOrNull()
        val wanted = longSide?.coerceAtMost(SettingsValidation.MAX_SIZE_RANGE.last)
        val maxSize = if (wanted != null && settings.maxSize in 1 until wanted) wanted else settings.maxSize
        return settings.copy(startApp = app, virtualDisplay = display, maxSize = maxSize, camera = null)
    }

    /** This phone's screen as a `new_display` value, so the remote app lays out like a local one. */
    fun localDisplaySpec(context: Context): String {
        val metrics = context.resources.displayMetrics
        var width = metrics.widthPixels
        var height = metrics.heightPixels
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = context.getSystemService(WindowManager::class.java).maximumWindowMetrics.bounds
            width = bounds.width()
            height = bounds.height()
        }
        // Portrait: apps chosen from a phone are used upright, whatever this screen shows now.
        val short = minOf(width, height).coerceIn(VirtualDisplaySpec.SIZE_RANGE)
        val long = maxOf(width, height).coerceIn(VirtualDisplaySpec.SIZE_RANGE)
        val dpi = metrics.densityDpi.coerceIn(VirtualDisplaySpec.DPI_RANGE)
        // Encoders want even sizes.
        return "${short and 1.inv()}x${long and 1.inv()}/$dpi"
    }
}
