package com.avrvstudios.sunstrip.refresh

import android.content.Context
import androidx.glance.appwidget.updateAll
import com.avrvstudios.sunstrip.data.Api
import com.avrvstudios.sunstrip.data.Attempt
import com.avrvstudios.sunstrip.data.Outcome
import com.avrvstudios.sunstrip.data.Place
import com.avrvstudios.sunstrip.data.Store
import com.avrvstudios.sunstrip.data.Trigger
import com.avrvstudios.sunstrip.data.Weather
import com.avrvstudios.sunstrip.widget.SunStripWidget
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withTimeoutOrNull

/** The one way that new weather gets into the app, whoever asks for it. */
object Refresher {
    private val lock = Mutex()
    /** Goes up after each attempt, so that an open page redraws. */
    val changes = MutableStateFlow(0)
    val busy = MutableStateFlow(false)
    /** Goes up before each widget redraw. */
    val redraws = MutableStateFlow(0)

    fun now() = System.currentTimeMillis() / 1000

    /** Returns null if a refresh is already running: repeat taps are ignored. */
    suspend fun refresh(
        context: Context, trigger: Trigger, catchUp: Boolean = true,
        fetch: suspend (Place) -> String = { Api.fetch(it, now()) },
    ): Outcome? {
        if (!lock.tryLock()) return null
        busy.value = true
        try {
            val store = Store(context)
            val place = store.place ?: return null
            val outcome = try {
                // 9 seconds in all, so a hanging source cannot hold up the widget or the alarm.
                val text = withTimeoutOrNull(9000) { fetch(place) } ?: throw Api.Failure(Outcome.SERVER)
                runCatching { Weather.parse(text) }.getOrElse { throw Api.Failure(Outcome.SERVER) }
                // The place may have been changed while this was on its way.
                if (store.place == place) store.saveWeather(text, now())
                Outcome.OK
            } catch (e: Api.Failure) { e.outcome }
            // A phone without internet for hours makes one entry, not dozens.
            if (outcome != Outcome.OFFLINE || trigger == Trigger.TAP || trigger == Trigger.BUTTON || store.history.firstOrNull()?.outcome != Outcome.OFFLINE)
                store.log(Attempt(now(), trigger, outcome))
            Schedule.setBackup(context, outcome == Outcome.OK)
            if (outcome == Outcome.OFFLINE && catchUp) Schedule.whenOnline(context)
            return outcome
        } finally {
            busy.value = false
            changes.update { it + 1 }
            lock.unlock()
            redraw(context)
        }
    }

    suspend fun redraw(context: Context) { redraws.update { it + 1 }; runCatching { SunStripWidget().updateAll(context) } }
}
