package com.avrvstudios.sunstrip

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.avrvstudios.sunstrip.data.Store
import com.avrvstudios.sunstrip.data.Trigger
import com.avrvstudios.sunstrip.refresh.Refresher
import com.avrvstudios.sunstrip.refresh.Schedule
import com.avrvstudios.sunstrip.ui.Page
import com.avrvstudios.sunstrip.ui.Words
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun attachBaseContext(base: Context) = super.attachBaseContext(Words.local(base))

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        Schedule.start(this) // puts the schedule back if the phone has dropped it
        setContent { Page() }
        if (savedInstanceState == null) arrived(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.action == TAP) taps.update { it + 1 }
        arrived(intent)
    }

    private fun arrived(intent: Intent) {
        if (Store(this).place == null) return
        if (intent.action == TAP) refresh(this, Trigger.TAP) else if (Schedule.due(this)) refresh(this, Trigger.AUTO)
    }

    companion object {
        val taps = MutableStateFlow(0)
        const val TAP = "com.avrvstudios.sunstrip.TAP"
        // Outlives the page, so leaving it does not stop a refresh half way.
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        fun refresh(context: Context, trigger: Trigger) {
            val app = context.applicationContext
            scope.launch { Refresher.refresh(app, trigger) }
        }
        fun redraw(context: Context) {
            val app = context.applicationContext
            scope.launch { Refresher.redraw(app) }
        }
    }
}
