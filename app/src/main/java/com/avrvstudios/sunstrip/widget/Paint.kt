package com.avrvstudios.sunstrip.widget

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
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

    private fun canvas(w: Float, h: Float, density: Float): Pair<Bitmap, Canvas> {
        val b = Bitmap.createBitmap((w * density).toInt().coerceAtLeast(1), (h * density).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        return b to Canvas(b).apply { scale(density, density) }
    }

    /** A part of the Sun's path: a good time, or a bad one. */
    data class Band(val from: Float, val to: Float, val good: Boolean)

    /** The path across the whole strip. Distance along it is time: halfway between rise and set is the middle. */
    private class Track(w: Float, h: Float) {
        val r = minOf(h * 0.23f, 11f)
        private val margin = r * 1.7f
        private val span = w - 2 * margin
        private val low = h - r * 1.65f
        private val rise = low - r * 1.75f
        fun x(f: Float) = margin + span * f
        fun y(f: Float) = low - rise * sin(Math.PI * f).toFloat()
        fun line(from: Float, to: Float) = Path().apply { for (i in 0..40) { val f = from + (to - from) * i / 40; if (i == 0) moveTo(x(f), y(f)) else lineTo(x(f), y(f)) } }
    }

    /**
     * The path and the stars, in one colour. The part already covered is stronger. The strip has no
     * background of its own, so the widget tints this layer with the style's text colour, which the
     * phone switches between light and dark.
     */
    fun path(w: Float, h: Float, density: Float, scene: Sky.Scene): Bitmap {
        val (bmp, c) = canvas(w, h, density)
        val t = Track(w, h)
        val f = scene.x.toFloat()
        if (scene.body != Sky.Body.SUN) stars(c, w, h, t.x(f), t.r * 1.7f)
        fun pen(width: Float, alpha: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = width; strokeCap = Paint.Cap.ROUND; color = ColorUtils.setAlphaComponent(Color.WHITE, alpha) }
        c.drawPath(t.line(0f, 1f), pen(1.6f, 105))
        if (f > 0) c.drawPath(t.line(0f, f), pen(2.2f, 225))
        return bmp
    }

    /** The Sun or Moon with the weather over it. Before it rises, it waits on the horizon, half seen. */
    fun body(w: Float, h: Float, density: Float, scene: Sky.Scene, condition: String?, plain: Boolean = false, bands: List<Band> = emptyList()): Bitmap {
        val (bmp, c) = canvas(w, h, density)
        val t = Track(w, h)
        val f = scene.x.toFloat()
        val x = t.x(f)
        val y = t.y(f)
        val low = ((abs(scene.x - 0.5) * 2 - 0.6) / 0.4).coerceIn(0.0, 1.0).toFloat() // 1 at the horizon
        val glow = if (plain) 0f else minOf(y, h - y, t.r * 2.4f)
        // Good and bad times lie on the path, each with the same mark as beside its words.
        for (b in bands) {
            c.drawPath(t.line(b.from, b.to), Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 4.5f; strokeCap = Paint.Cap.ROUND; color = if (b.good) GOOD else BAD })
            val middle = (b.from + b.to) / 2
            val size = minOf(10f, h * 0.34f)
            if (abs(t.x(middle) - x) > t.r * 1.7f + size / 2) { c.save(); c.translate(t.x(middle) - size / 2, t.y(middle) - size / 2); mark(c, size, b.good); c.restore() }
        }
        when (scene.body) {
            Sky.Body.SUN -> sun(c, x, y, t.r, low, glow)
            Sky.Body.MOON -> moon(c, x, y, t.r, scene.phase, glow = glow)
            Sky.Body.STARS -> if (scene.next != null) {
                val layer = c.saveLayerAlpha(null, 120)
                if (scene.next == Sky.Body.MOON) moon(c, x, y, t.r, scene.phase) else sun(c, x, y, t.r, 1f, 0f)
                c.restoreToCount(layer)
            }
        }
        val shift = if (x > w - t.r * 3.2f) -t.r * 0.55f else t.r * 0.55f
        weather(c, if (scene.body == Sky.Body.STARS) w / 2 else x + shift, if (scene.body == Sky.Body.STARS) t.y(0.5f) + t.r * 0.45f else y + t.r * 0.45f, t.r, condition, grey = true)
        return bmp
    }

    // The six steps of India's scale take equal parts of the bar, in the colours of the official one.
    private val SCALE = intArrayOf(0xFF2E9E5B.toInt(), 0xFF8CBF3F.toInt(), 0xFFF2B92B.toInt(), 0xFFEB8A2F.toInt(), 0xFFD9443A.toInt(), 0xFF8B1E3F.toInt())
    private val AQI = listOf(0, 50, 100, 200, 300, 400, 500)
    private val DUST = listOf(0, 30, 60, 90, 120, 250, 380)
    fun along(v: Double, dust: Boolean): Float {
        val steps = if (dust) DUST else AQI
        val i = (1..6).firstOrNull { v <= steps[it] } ?: return 1f
        return ((i - 1 + (v - steps[i - 1]) / (steps[i] - steps[i - 1])) / 6).toFloat()
    }

    /** A bar from green through amber to red, with a mark at the reading. */
    fun gauge(w: Float, h: Float, density: Float, at: Float): Bitmap {
        val (bmp, c) = canvas(w, h, density)
        val bar = RectF(1f, h * 0.2f, w - 1f, h * 0.8f)
        val spots = FloatArray(6) { (it + 0.5f) / 6 }
        c.drawRoundRect(bar, bar.height() / 2, bar.height() / 2, Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = LinearGradient(bar.left, 0f, bar.right, 0f, SCALE, spots, Shader.TileMode.CLAMP) })
        val x = (bar.left + bar.width() * at).coerceIn(3.2f, w - 3.2f)
        c.drawRoundRect(RectF(x - 3.2f, 0f, x + 3.2f, h), 3.2f, 3.2f, fill(Color.WHITE))
        c.drawRoundRect(RectF(x - 1.8f, 1.4f, x + 1.8f, h - 1.4f), 1.8f, 1.8f, fill(0xFF14183A.toInt()))
        return bmp
    }

    /** A tick for the good time, a cross for the bad one, so that colour is not the only sign. */
    fun mark(size: Float, density: Float, good: Boolean): Bitmap = canvas(size, size, density).let { (b, c) -> mark(c, size, good); b }

    private val GOOD = 0xFF1B8A53.toInt()
    private val BAD = 0xFFD13B3B.toInt()

    private fun mark(c: Canvas, size: Float, good: Boolean) {
        c.save()
        c.scale(size / 16, size / 16)
        c.drawCircle(8f, 8f, 7.5f, fill(if (good) GOOD else BAD))
        val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; strokeWidth = 2f; strokeCap = Paint.Cap.ROUND; style = Paint.Style.STROKE; strokeJoin = Paint.Join.ROUND }
        if (good) c.drawPath(Path().apply { moveTo(4.8f, 8.3f); lineTo(7f, 10.5f); lineTo(11.2f, 5.8f) }, pen)
        else { c.drawLine(5.5f, 5.5f, 10.5f, 10.5f, pen); c.drawLine(10.5f, 5.5f, 5.5f, 10.5f, pen) }
        c.restore()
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
