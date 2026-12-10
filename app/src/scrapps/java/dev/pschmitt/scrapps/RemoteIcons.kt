package dev.pschmitt.scrapps

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF

/**
 * The icons Scrapps puts on the home screen and in the app drawer for remote apps: the remote
 * app's own icon, by default with a small Scrapps badge so a remote app is told apart from a
 * local one at a glance.
 */
internal object RemoteIcons {
    private const val PREFS = "scrapps"
    private const val KEY_BADGE = "badge_icons"
    private const val BADGE_GREEN = 0xFF0F9D58.toInt()

    fun badgeEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_BADGE, true)

    fun setBadgeEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_BADGE, enabled).apply()
    }

    /**
     * The icon as a launcher shows it, [size] pixels square: for an adaptive remote icon its
     * visible middle (what the helper renders), else the legacy icon. Badged when enabled.
     */
    fun visible(context: Context, app: RemoteApp, size: Int): Bitmap {
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        val icon = app.icon
        if (icon != null) canvas.drawBitmap(icon, null, Rect(0, 0, size, size), paint) else canvas.drawColor(Color.GRAY)
        if (badgeEnabled(context)) drawBadge(canvas, size.toFloat())
        return out
    }

    /**
     * A full adaptive-icon layer (108 dp worth) whose middle two thirds, the part a launcher
     * masks and shows, is [visible]. The rim repeats [visible] scaled up, so a launcher that
     * moves or scales the layer shows matching colours instead of a hard edge.
     */
    fun adaptiveLayer(visible: Bitmap, size: Int): Bitmap {
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        canvas.drawBitmap(visible, null, Rect(0, 0, size, size), paint)
        val third = size / 6
        canvas.drawBitmap(visible, null, Rect(third, third, size - third, size - third), paint)
        return out
    }

    /**
     * A green disc with the Scrapps glyph (a screen with a play triangle) in the lower right,
     * kept inside the circle that the roundest launcher masks leave visible.
     */
    private fun drawBadge(canvas: Canvas, size: Float) {
        val cx = size * 0.71f
        val cy = size * 0.71f
        val radius = size * 0.15f
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.color = Color.WHITE
        canvas.drawCircle(cx, cy, radius, paint)
        paint.color = BADGE_GREEN
        canvas.drawCircle(cx, cy, radius * 0.86f, paint)
        // The launcher glyph, scaled: a rounded screen outline and a play triangle.
        val unit = radius / 26f
        paint.color = Color.WHITE
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = unit * 5f
        val screen = RectF(cx - unit * 12f, cy - unit * 17f, cx + unit * 12f, cy + unit * 17f)
        canvas.drawRoundRect(screen, unit * 4f, unit * 4f, paint)
        paint.style = Paint.Style.FILL
        val play = Path().apply {
            moveTo(cx - unit * 4f, cy - unit * 7f)
            lineTo(cx + unit * 8f, cy)
            lineTo(cx - unit * 4f, cy + unit * 7f)
            close()
        }
        canvas.drawPath(play, paint)
    }
}
