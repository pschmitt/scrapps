package dev.pschmitt.scrapps

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import com.scrcpy.remote.data.SavedDevice
import com.scrcpy.remote.ui.ShortcutTrust
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/**
 * Builds the launcher APK that puts one remote app in the app drawer: the `:stub` template with
 * its manifest strings and icon replaced, signed by [StubSigner]. See stub/README.md.
 */
internal object StubApk {
    private const val TEMPLATE_ASSET = "scrapps-stub.apk"
    private const val TEMPLATE_PACKAGE = "dev.pschmitt.scrapps.stubtemplate"
    private const val PACKAGE_PREFIX = "dev.pschmitt.scrapps.remote.a"
    private const val ICON_PX = 432

    /** The stub's package name: stable per saved device and remote app. */
    fun packageName(device: SavedDevice, app: RemoteApp): String {
        val digest = MessageDigest.getInstance("SHA-256").digest("${device.id}/${app.packageName}".toByteArray())
        return PACKAGE_PREFIX + digest.take(8).joinToString("") { "%02x".format(it.toInt() and 255) }
    }

    fun isStub(packageName: String): Boolean = packageName.startsWith(PACKAGE_PREFIX)

    /** Writes the signed stub for [app] on [device] to a new file in the cache directory. */
    fun build(context: Context, device: SavedDevice, app: RemoteApp): File {
        val dir = File(context.cacheDir, "stubs").apply { mkdirs() }
        val template = File(dir, "template.apk")
        context.assets.open(TEMPLATE_ASSET).use { input -> template.outputStream().use(input::copyTo) }
        val values = mapOf(
            TEMPLATE_PACKAGE to packageName(device, app),
            "SCRAPPS_LABEL_PLACEHOLDER" to app.label,
            "SCRAPPS_TARGET_PLACEHOLDER" to context.packageName,
            "SCRAPPS_DEVICE_PLACEHOLDER" to device.id,
            "SCRAPPS_APP_PLACEHOLDER" to app.packageName,
            "SCRAPPS_NONCE_PLACEHOLDER" to ShortcutTrust.nonce(context),
        )
        val (foreground, background) = iconLayers(app)
        val unsigned = File(dir, "unsigned.apk")
        ZipFile(template).use { zip ->
            ZipOutputStream(unsigned.outputStream().buffered()).use { out ->
                for (entry in zip.entries()) {
                    if (entry.isDirectory || entry.name.startsWith("META-INF/")) continue
                    val original = zip.getInputStream(entry).use { it.readBytes() }
                    val data = when {
                        entry.name == "AndroidManifest.xml" -> AxmlStrings.rewrite(original) { values[it] ?: it }
                        entry.name.endsWith(".png") -> when (pngWidth(original)) {
                            4 -> foreground
                            2 -> background
                            else -> original
                        }
                        else -> original
                    }
                    out.putNextEntry(copyEntry(entry, data))
                    out.write(data)
                    out.closeEntry()
                }
            }
        }
        val signed = File(dir, "${packageName(device, app)}.apk")
        StubSigner.sign(context, unsigned, signed)
        unsigned.delete()
        template.delete()
        return signed
    }

    /** Keeps stored entries stored (resources.arsc must be), which needs their size and CRC upfront. */
    private fun copyEntry(entry: ZipEntry, data: ByteArray): ZipEntry =
        ZipEntry(entry.name).apply {
            if (entry.method == ZipEntry.STORED) {
                method = ZipEntry.STORED
                size = data.size.toLong()
                compressedSize = data.size.toLong()
                crc = CRC32().apply { update(data) }.value
            } else {
                method = ZipEntry.DEFLATED
            }
        }

    private fun pngWidth(png: ByteArray): Int {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(png, 0, png.size, options)
        return options.outWidth
    }

    /**
     * The adaptive icon's layers. The helper renders an adaptive remote icon as its visible part
     * (the middle 72 of 108 dp), so it fills the middle two thirds of the foreground and, scaled
     * up, the background, which keeps its edges when a launcher moves the layers. A legacy icon
     * sits smaller on white, like Android shows legacy icons itself.
     */
    private fun iconLayers(app: RemoteApp): Pair<ByteArray, ByteArray> {
        val icon = app.icon
        val foreground = Bitmap.createBitmap(ICON_PX, ICON_PX, Bitmap.Config.ARGB_8888)
        val background = Bitmap.createBitmap(ICON_PX, ICON_PX, Bitmap.Config.ARGB_8888)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        Canvas(background).drawColor(Color.WHITE)
        if (icon != null) {
            val third = ICON_PX / 6
            if (app.adaptive) {
                Canvas(foreground).drawBitmap(icon, null, Rect(third, third, ICON_PX - third, ICON_PX - third), paint)
                Canvas(background).drawBitmap(icon, null, Rect(0, 0, ICON_PX, ICON_PX), paint)
            } else {
                val inset = ICON_PX / 4
                Canvas(foreground).drawBitmap(icon, null, Rect(inset, inset, ICON_PX - inset, ICON_PX - inset), paint)
            }
        } else {
            Canvas(background).drawColor(Color.GRAY)
        }
        return png(foreground) to png(background)
    }

    private fun png(bitmap: Bitmap): ByteArray =
        ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
}
