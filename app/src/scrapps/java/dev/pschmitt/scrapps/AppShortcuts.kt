package dev.pschmitt.scrapps

import android.content.Context
import android.content.Intent
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.scrcpy.remote.data.SavedDevice
import com.scrcpy.remote.ui.ShortcutTrust

/** Pins home screen icons that open one remote app; see [AppShortcutActivity]. */
internal object AppShortcuts {
    const val EXTRA_DEVICE_ID = "dev.pschmitt.scrapps.DEVICE_ID"
    const val EXTRA_APP = "dev.pschmitt.scrapps.APP"
    const val EXTRA_NONCE = "dev.pschmitt.scrapps.NONCE"
    const val ACTION = "dev.pschmitt.scrapps.OPEN_REMOTE_APP"

    fun supported(context: Context): Boolean = ShortcutManagerCompat.isRequestPinShortcutSupported(context)

    fun requestPin(context: Context, device: SavedDevice, app: RemoteApp): Boolean {
        val intent = Intent(context, AppShortcutActivity::class.java)
            .setAction(ACTION)
            .putExtra(EXTRA_DEVICE_ID, device.id)
            .putExtra(EXTRA_APP, app.packageName)
            .putExtra(EXTRA_NONCE, ShortcutTrust.nonce(context))
        val shortcut = ShortcutInfoCompat.Builder(context, "app:${device.id}:${app.packageName}")
            .setShortLabel(app.label)
            .setLongLabel("${app.label} · ${device.name.ifBlank { device.host }}")
            .setIcon(icon(context, app))
            .setIntent(intent)
            .build()
        return ShortcutManagerCompat.requestPinShortcut(context, shortcut, null)
    }

    private fun icon(context: Context, app: RemoteApp): IconCompat {
        val visible = RemoteIcons.visible(context, app, ICON_PX)
        return if (app.adaptive) {
            IconCompat.createWithAdaptiveBitmap(RemoteIcons.adaptiveLayer(visible, ICON_PX * 3 / 2))
        } else {
            IconCompat.createWithBitmap(visible)
        }
    }

    private const val ICON_PX = 288
}
