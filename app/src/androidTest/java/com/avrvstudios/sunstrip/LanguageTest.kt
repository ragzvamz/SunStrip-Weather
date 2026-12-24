package com.avrvstudios.sunstrip

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.ExperimentalGlanceApi
import androidx.glance.appwidget.compose
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.avrvstudios.sunstrip.data.Place
import com.avrvstudios.sunstrip.data.Places
import com.avrvstudios.sunstrip.data.Store
import com.avrvstudios.sunstrip.refresh.Refresher
import com.avrvstudios.sunstrip.widget.Style
import com.avrvstudios.sunstrip.widget.SunStripWidget
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Draws the widget in all six languages with a real phone's fonts, and checks that nothing is cut. */
@RunWith(AndroidJUnit4::class)
class LanguageTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val store = Store(context)
    private val out = File(context.filesDir, "shots").apply { mkdirs() }
    private val problems = mutableListOf<String>()

    private fun texts(v: View): List<TextView> = when {
        v.visibility != View.VISIBLE -> emptyList()
        v is TextView -> listOf(v)
        v is ViewGroup -> (0 until v.childCount).flatMap { texts(v.getChildAt(it)) }
        else -> emptyList()
    }

    @OptIn(ExperimentalGlanceApi::class)
    private fun draw(name: String, w: Int, h: Int, keep: Boolean) {
        val views = runBlocking { SunStripWidget().compose(context, size = DpSize(w.dp, h.dp)) }
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val d = context.resources.displayMetrics.density
            val frame = FrameLayout(context)
            frame.addView(views.apply(context, frame))
            frame.measure(View.MeasureSpec.makeMeasureSpec((w * d).toInt(), View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec((h * d).toInt(), View.MeasureSpec.EXACTLY))
            frame.layout(0, 0, frame.measuredWidth, frame.measuredHeight)
            if (keep) Bitmap.createBitmap(frame.measuredWidth, frame.measuredHeight, Bitmap.Config.ARGB_8888).let { b -> frame.draw(Canvas(b)); File(out, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
            for (t in texts(frame).filter { it.text.isNotEmpty() }) {
                var v: View = t; var x = 0; var y = 0
                while (v !== frame) {
                    x += v.left; y += v.top; v = v.parent as View
                    if (y < 0 || y + t.height > v.height + 1 || x + t.width > v.width + 1) { problems += "$name: '${t.text}' is cut by its box"; break }
                }
                val l = t.layout
                if (l == null || l.height > t.height + 1 || l.lineCount > 1 && l.getLineEnd(0) < t.text.length || l.getLineWidth(0) > t.width + 1) problems += "$name: '${t.text}' does not fit"
                if (t.textSize / d / context.resources.configuration.fontScale < 9f) problems += "$name: '${t.text}' is too small to read (${t.textSize / d})"
            }
        }
    }

    @Test fun everyLanguage() {
        val now = Refresher.now()
        val place = runBlocking { Places.search(context, "Bengaluru").first().place }
        store.place = place
        val rain = """{"expected":true,"now":false,"startsAt":${now + 4 * 3600},"chance":80}"""
        for ((i, language) in listOf("en", "hi", "te", "kn", "ta", "ml").withIndex()) {
            store.language = language
            for (style in Style.entries) for (calendar in listOf(false, true)) for (wet in listOf(false, true)) {
                store.style = style; store.calendar = calendar
                store.saveWeather(if (wet) sample(now, condition = "thunder", rain = rain) else sample(now), now)
                for ((w, h) in listOf(140 to 150, 165 to 190, 165 to 300, 300 to 120, 340 to 160, 340 to 230, 340 to 400))
                    draw("lang-$language-${if (calendar) "cal" else "plain"}-${if (wet) "rain" else "dry"}-${w}x$h", w, h, style.ordinal == i % 5)
            }
        }
        store.language = ""; store.calendar = false; store.style = Style.GLASS
        assertTrue(problems.distinct().joinToString("\n", "${problems.size} problems\n"), problems.isEmpty())
    }
}
