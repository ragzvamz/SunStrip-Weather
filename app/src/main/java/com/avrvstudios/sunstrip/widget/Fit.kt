package com.avrvstudios.sunstrip.widget

import android.content.Context
import android.graphics.Paint
import android.graphics.Typeface
import android.util.TypedValue

/** Measures text, so that each line is made small enough to show whole. */
class Fit(context: Context) {
    private val metrics = context.resources.displayMetrics
    private val plain = Paint()
    private val bold = Paint().apply { typeface = Typeface.DEFAULT_BOLD }

    /** Width in dp, with 6% to spare for phones whose own font is wider. */
    fun width(text: String, sp: Float, heavy: Boolean): Float {
        val p = if (heavy) bold else plain
        p.textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sp, metrics)
        return p.measureText(text) / metrics.density * 1.06f
    }

    /** The largest size up to [sp] at which [text] fits in [room] dp. */
    fun size(text: String, room: Float, sp: Int, heavy: Boolean = false, least: Float = 8f): Float {
        var s = sp.toFloat()
        while (s > least && width(text, s, heavy) > room) s -= 0.5f
        return s
    }

    /** The first wording that fits at a comfortable size, or else at a small one, or else the last. */
    fun wording(options: List<String>, room: Float, heavy: Boolean) =
        options.firstOrNull { width(it, 12f, heavy) <= room } ?: options.firstOrNull { width(it, 10f, heavy) <= room } ?: options.last()
}
