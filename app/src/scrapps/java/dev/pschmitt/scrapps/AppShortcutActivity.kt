package dev.pschmitt.scrapps

import android.app.Activity
import android.os.Bundle
import android.widget.Toast
import com.scrcpy.remote.R
import com.scrcpy.remote.data.DeviceRepository
import com.scrcpy.remote.ui.ShortcutTrust
import java.security.MessageDigest

/**
 * Where a pinned remote-app icon lands. Exported, because a launcher starts it, so it only acts
 * on intents carrying this install's shortcut nonce and naming a device the user has saved.
 */
class AppShortcutActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val presented = intent.getStringExtra(AppShortcuts.EXTRA_NONCE)
        val expected = ShortcutTrust.nonce(this)
        val trusted = intent.action == AppShortcuts.ACTION && presented != null &&
            MessageDigest.isEqual(presented.toByteArray(), expected.toByteArray())
        val app = intent.getStringExtra(AppShortcuts.EXTRA_APP)?.takeIf(ScrappsLaunch::isPackageName)
        val deviceId = intent.getStringExtra(AppShortcuts.EXTRA_DEVICE_ID)
        when {
            !trusted || app == null -> toast(R.string.scrapps_shortcut_untrusted)
            else -> {
                val device = DeviceRepository.get(this).getDevices().firstOrNull { it.id == deviceId }
                if (device == null) {
                    toast(R.string.scrapps_device_gone)
                } else {
                    startActivity(ScrappsLaunch.mirrorIntent(this, device.host, device.port, device.id, app))
                }
            }
        }
        finish()
    }

    private fun toast(message: Int) = Toast.makeText(this, message, Toast.LENGTH_LONG).show()
}
