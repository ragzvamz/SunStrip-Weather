package com.avrvstudios.sunstrip.widget

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import androidx.core.graphics.ColorUtils
import com.avrvstudios.sunstrip.sky.Sky
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** Draws the sky strip and the small weather symbols. Sizes are in dp, scaled by the screen's density. */
object SkyPainter {
    private fun fill(color: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
    private fun wet(c: String?) = c in setOf("light_rain", "rain", "heavy_rain", "thunder")

    /** A stretch of the Sun's path: a good time, or a bad one. */
    data class Band(val from: Float, val to: Float, val good: Boolean)

    private fun canvas(w: Float, h: Float, density: Float): Pair<Bitmap, Canvas> {
        val b = Bitmap.createBitmap((w * density).toInt().coerceAtLeast(1), (h * density).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        return b to Canvas(b).apply { scale(density, density) }
    }

    private class Track(val w: Float, val h: Float) {
        val r = h * 0.24f
        // The body stays whole at both edges. Its path is an arc, highest halfway.
        val margin = r * 1.75f
        fun x(f: Float) = margin + (w - 2 * margin) * f
        fun y(f: Float) = h * 0.61f - h * 0.17f * sin(Math.PI * f).toFloat()
        fun line(from: Float, to: Float, steps: Int) = Path().apply { for (i in 0..steps) { val f = from + (to - from) * i / steps; if (i == 0) moveTo(x(f), y(f)) else lineTo(x(f), y(f)) } }
    }

    /**
     * The path and the stars, in one colour. The strip has no background of its own, so the widget
     * tints this layer with the style's text colour, which the phone switches between light and dark.
     */
    fun path(w: Float, h: Float, density: Float, scene: Sky.Scene): Bitmap {
        val (bmp, c) = canvas(w, h, density)
        val t = Track(w, h)
        if (scene.body != Sky.Body.SUN) stars(c, w, h, if (scene.body == Sky.Body.MOON) t.x(scene.x.toFloat()) else -100f, t.r * 1.6f)
        c.drawPath(t.line(0f, 1f, 40), Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 1.5f; strokeCap = Paint.Cap.ROUND; color = 0x8CFFFFFF.toInt() })
        return bmp
    }

    /** The Sun or Moon with the weather over it, and the calendar's good and bad times. */
    fun body(w: Float, h: Float, density: Float, scene: Sky.Scene, condition: String?, plain: Boolean = false, bands: List<Band> = emptyList()): Bitmap {
        val (bmp, c) = canvas(w, h, density)
        val t = Track(w, h)
        // Good times are a solid green line, bad ones a broken red line, so colour is not the only sign.
        for (b in bands) for (edge in listOf(true, false)) c.drawPath(t.line(b.from, b.to, 12), Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = if (edge) 6f else 4f
            color = if (edge) Color.WHITE else if (b.good) 0xFF14804A.toInt() else 0xFFC62828.toInt()
            if (!edge && !b.good) pathEffect = DashPathEffect(floatArrayOf(4f, 2.5f), 0f)
        })
        val x = t.x(scene.x.toFloat())
        val y = t.y(scene.x.toFloat())
        val low = ((abs(scene.x - 0.5) * 2 - 0.6) / 0.4).coerceIn(0.0, 1.0).toFloat() // 1 at the horizon
        when (scene.body) {
            Sky.Body.SUN -> sun(c, x, y, t.r, low, if (plain) 0f else minOf(y, h - y))
            Sky.Body.MOON -> moon(c, x, y, t.r, scene.phase, glow = if (plain) 0f else minOf(y, h - y))
            Sky.Body.STARS -> Unit
        }
        val shift = if (x > w - t.r * 3.2f) -t.r * 0.55f else t.r * 0.55f
        weather(c, if (scene.body == Sky.Body.STARS) w / 2 else x + shift, y + t.r * 0.45f, t.r, condition, grey = true)
        return bmp
    }

    fun symbol(size: Float, density: Float, condition: String?, day: Boolean): Bitmap {
        val px = (size * density).toInt()
        val bmp = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp).apply { scale(density, density) }
        val r = size * 0.23f
        val alone = condition == "clear" || condition == null
        val x = if (alone) size / 2 else size * 0.40f
        val y = if (alone) size / 2 else size * 0.40f
        if (alone || condition == "partly_cloudy") { if (day) sun(c, x, y, r, 0f, 0f) else moon(c, x, y, r * 1.1f, 60.0, plain = true) }
        weather(c, size * (if (condition == "partly_cloudy") 0.56f else 0.5f), size * (if (condition == "partly_cloudy") 0.60f else 0.48f), r * 1.05f, condition, grey = true)
        return bmp
    }

    private fun sun(c: Canvas, x: Float, y: Float, r: Float, low: Float, /** Its reach, which must stay inside the picture. */ glow: Float) {
        val inner = ColorUtils.blendARGB(0xFFFFE680.toInt(), 0xFFFFC46B.toInt(), low)
        val outer = ColorUtils.blendARGB(0xFFFFB62E.toInt(), 0xFFFF7A3C.toInt(), low)
        if (glow > 0) c.drawCircle(x, y, glow, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(x, y, glow, intArrayOf(ColorUtils.setAlphaComponent(inner, 230), ColorUtils.setAlphaComponent(inner, 0)), null, Shader.TileMode.CLAMP)
        })
        val ray = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = outer; strokeWidth = r * 0.26f; strokeCap = Paint.Cap.ROUND }
        for (i in 0 until 8) {
            val a = Math.PI * i / 4
            c.drawLine(x + r * 1.30f * cos(a).toFloat(), y + r * 1.30f * sin(a).toFloat(), x + r * 1.58f * cos(a).toFloat(), y + r * 1.58f * sin(a).toFloat(), ray)
        }
        c.drawCircle(x, y, r, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(x - r * 0.35f, y - r * 0.35f, r * 1.5f, inner, outer, Shader.TileMode.CLAMP)
        })
    }

    private fun moon(c: Canvas, x: Float, y: Float, r: Float, phase: Double, plain: Boolean = false, glow: Float = 0f) {
        if (!plain) {
            if (glow > 0) c.drawCircle(x, y, glow, Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = RadialGradient(x, y, glow, 0x669AA4E0, 0x009AA4E0, Shader.TileMode.CLAMP) })
            c.drawCircle(x, y, r + 0.7f, fill(0xFF7E84AD.toInt())) // a rim, so that a full Moon shows on white
            c.drawCircle(x, y, r, fill(0xFF4A5080.toInt())) // the dark part, faintly seen
        }
        // The lit part: half a disc, plus or minus half an oval. Waxing is lit on the right.
        val lit = (1 - cos(Math.toRadians(phase))) / 2
        val waxing = phase < 180
        val oval = (r * abs(1 - 2 * lit)).toFloat()
        val disc = RectF(x - r, y - r, x + r, y + r)
        val mid = RectF(x - oval, y - r, x + oval, y + r)
        val shape = Path().apply {
            arcTo(disc, -90f, if (waxing) 180f else -180f, true)
            arcTo(mid, 90f, if ((lit > 0.5) == waxing) 180f else -180f)
            close()
        }
        c.drawPath(shape, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(x - r * 0.3f, y - r * 0.3f, r * 1.6f, if (plain) 0xFFB9B4F0.toInt() else 0xFFFFF9E3.toInt(), if (plain) 0xFF7C78D8.toInt() else 0xFFD9D2B8.toInt(), Shader.TileMode.CLAMP)
        })
    }

    private fun stars(c: Canvas, w: Float, h: Float, gap: Float, near: Float) {
        val n = (w / 16).toInt().coerceIn(6, 26)
        for (i in 0 until n) {
            val x = (w * ((i * 0.61803399 + 0.13) % 1.0)).toFloat()
            if (abs(x - gap) < near) continue // none in front of the Moon
            c.drawCircle(x, (h * (0.10 + 0.74 * ((i * 0.75487767 + 0.31) % 1.0))).toFloat(), if (i % 4 == 0) 1.1f else 0.75f, fill(if (i % 3 == 0) 0xE6FFFFFF.toInt() else 0x99FFFFFF.toInt()))
        }
    }

    private fun weather(c: Canvas, x: Float, y: Float, r: Float, condition: String?, grey: Boolean = false) {
        if (condition == null || condition == "clear") return
        val rain = wet(condition)
        val cy = if (rain || condition == "snow") y - r * 0.35f else y
        val base = if (rain) 0xFFD3DBE8.toInt() else Color.WHITE
        val color = if (grey) (if (rain) 0xFF7F8FB0.toInt() else 0xFF9AA8C4.toInt()) else base
        val p = fill(color)
        if (condition == "fog") {
            val line = Paint(p).apply { strokeWidth = r * 0.30f; strokeCap = Paint.Cap.ROUND }
            for (i in -1..1) c.drawLine(x - r * (1.3f - 0.25f * abs(i)), y + i * r * 0.62f, x + r * (1.3f - 0.25f * abs(i)), y + i * r * 0.62f, line)
            return
        }
        c.drawRoundRect(RectF(x - r * 1.35f, cy - r * 0.05f, x + r * 1.35f, cy + r * 0.75f), r * 0.4f, r * 0.4f, p)
        c.drawCircle(x - r * 0.45f, cy, r * 0.58f, p)
        c.drawCircle(x + r * 0.42f, cy - r * 0.10f, r * 0.72f, p)
        if (rain) {
            val drops = if (condition == "light_rain") 2 else 3
            val d = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = if (grey) 0xFF3D8BE8.toInt() else 0xFF2F6FD0.toInt(); strokeWidth = r * 0.24f; strokeCap = Paint.Cap.ROUND }
            for (i in 0 until drops) { val dx = x + r * (i - (drops - 1) / 2f) * 0.75f; c.drawLine(dx + r * 0.1f, cy + r * 1.1f, dx - r * 0.1f, cy + r * 1.42f, d) }
        }
        if (condition == "thunder") c.drawPath(Path().apply {
            moveTo(x + r * 0.15f, cy + r * 0.15f); lineTo(x - r * 0.4f, cy + r * 0.95f); lineTo(x, cy + r * 0.95f); lineTo(x - r * 0.18f, cy + r * 1.6f)
            lineTo(x + r * 0.5f, cy + r * 0.7f); lineTo(x + r * 0.1f, cy + r * 0.7f); close()
        }, fill(0xFFFFC02E.toInt()))
        if (condition == "snow") for (i in -1..1) c.drawCircle(x + i * r * 0.7f, cy + r * 1.2f, r * 0.16f, fill(if (grey) 0xFF7FA8D8.toInt() else Color.WHITE))
    }
}
