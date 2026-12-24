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

    /** A stretch of the Sun's path: a good time, or a bad one. */
    data class Band(val from: Float, val to: Float, val good: Boolean)

    fun strip(w: Float, h: Float, density: Float, scene: Sky.Scene, condition: String?, plain: Boolean = false, bands: List<Band> = emptyList()): Bitmap {
        val bmp = Bitmap.createBitmap((w * density).toInt().coerceAtLeast(1), (h * density).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp).apply { scale(density, density) }
        val box = RectF(0f, 0f, w, h)
        val round = h * 0.36f
        val sun = scene.body == Sky.Body.SUN
        val low = if (sun) (abs(scene.x - 0.5) * 2).let { ((it - 0.6) / 0.4).coerceIn(0.0, 1.0) }.toFloat() else 0f // 1 at the horizon
        val grey = condition in setOf("cloudy", "fog", "snow") || wet(condition)
        val sky = when {
            !sun -> intArrayOf(0xFF0E1433.toInt(), 0xFF2A2F63.toInt())
            grey -> intArrayOf(0xFF6E86A6.toInt(), 0xFFA9BACD.toInt())
            else -> intArrayOf(ColorUtils.blendARGB(0xFF3C8DE6.toInt(), 0xFF5A62B8.toInt(), low), ColorUtils.blendARGB(0xFFA6D8FA.toInt(), 0xFFFFB27A.toInt(), low))
        }
        if (plain) ColorUtils.blendARGB(sky[0], sky[1], 0.45f).let { sky[0] = it; sky[1] = it } // one flat colour
        c.clipPath(Path().apply { addRoundRect(box, round, round, Path.Direction.CW) })
        c.drawRect(box, Paint().apply { shader = LinearGradient(0f, 0f, 0f, h, sky, null, Shader.TileMode.CLAMP) })
        if (!sun) stars(c, w, h)

        // The body stays whole at both edges. Its path is an arc, highest halfway.
        val r = h * 0.25f
        val margin = r * 1.75f
        val x = margin + (w - 2 * margin) * scene.x.toFloat()
        fun y(f: Float) = h * 0.60f - h * 0.19f * sin(Math.PI * f).toFloat()
        val path = Path()
        for (i in 0..40) { val f = i / 40f; val px = margin + (w - 2 * margin) * f; if (i == 0) path.moveTo(px, y(f)) else path.lineTo(px, y(f)) }
        c.drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = 1.4f; strokeCap = Paint.Cap.ROUND; color = 0x73FFFFFF
        })
        // Good times are a solid green line, bad ones a broken red line, so colour is not the only sign.
        for (b in bands) {
            val part = Path()
            for (i in 0..12) { val f = b.from + (b.to - b.from) * i / 12; val px = margin + (w - 2 * margin) * f; if (i == 0) part.moveTo(px, y(f)) else part.lineTo(px, y(f)) }
            for (edge in listOf(true, false)) c.drawPath(part, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE; strokeWidth = if (edge) 6f else 4f
                color = if (edge) Color.WHITE else if (b.good) 0xFF14804A.toInt() else 0xFFC62828.toInt()
                if (!edge && !b.good) pathEffect = DashPathEffect(floatArrayOf(4f, 2.5f), 0f)
            })
        }
        val cy = y(scene.x.toFloat())
        when (scene.body) {
            Sky.Body.SUN -> sun(c, x, cy, r, low, glow = !plain)
            Sky.Body.MOON -> moon(c, x, cy, r, scene.phase)
            Sky.Body.STARS -> Unit
        }
        val shift = if (x > w - r * 3.2f) -r * 0.55f else r * 0.55f
        weather(c, if (scene.body == Sky.Body.STARS) w / 2 else x + shift, cy + r * 0.45f, r, condition)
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
        if (alone || condition == "partly_cloudy") { if (day) sun(c, x, y, r, 0f, glow = false) else moon(c, x, y, r * 1.1f, 60.0, plain = true) }
        weather(c, size * (if (condition == "partly_cloudy") 0.56f else 0.5f), size * (if (condition == "partly_cloudy") 0.60f else 0.48f), r * 1.05f, condition, grey = true)
        return bmp
    }

    private fun sun(c: Canvas, x: Float, y: Float, r: Float, low: Float, glow: Boolean = true) {
        val inner = ColorUtils.blendARGB(0xFFFFE680.toInt(), 0xFFFFC46B.toInt(), low)
        val outer = ColorUtils.blendARGB(0xFFFFB62E.toInt(), 0xFFFF7A3C.toInt(), low)
        if (glow) c.drawCircle(x, y, r * 2.6f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(x, y, r * 2.6f, intArrayOf(ColorUtils.setAlphaComponent(inner, 190), ColorUtils.setAlphaComponent(inner, 0)), null, Shader.TileMode.CLAMP)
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

    private fun moon(c: Canvas, x: Float, y: Float, r: Float, phase: Double, plain: Boolean = false) {
        if (!plain) {
            c.drawCircle(x, y, r * 2.2f, Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = RadialGradient(x, y, r * 2.2f, 0x55E6EAFF, 0x00E6EAFF, Shader.TileMode.CLAMP) })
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
            shader = RadialGradient(x - r * 0.3f, y - r * 0.3f, r * 1.6f, if (plain) 0xFFB9B4F0.toInt() else 0xFFFFFDF2.toInt(), if (plain) 0xFF7C78D8.toInt() else 0xFFD5D6E6.toInt(), Shader.TileMode.CLAMP)
        })
    }

    private fun stars(c: Canvas, w: Float, h: Float) {
        val n = (w / 16).toInt().coerceIn(6, 26)
        for (i in 0 until n) {
            val a = (i * 0.61803399 + 0.13) % 1.0
            val b = (i * 0.75487767 + 0.31) % 1.0
            c.drawCircle((w * a).toFloat(), (h * (0.10 + 0.74 * b)).toFloat(), if (i % 4 == 0) 0.95f else 0.6f, fill(if (i % 3 == 0) 0xE6FFFFFF.toInt() else 0x99FFFFFF.toInt()))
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
