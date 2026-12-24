package com.avrvstudios.sunstrip.refresh

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.avrvstudios.sunstrip.data.Store
import com.avrvstudios.sunstrip.data.Trigger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit

/**
 * Two independent triggers keep the widget fresh. Scheduled work runs at each interval.
 * If it is late, an alarm that also fires while the phone sleeps does the refresh instead.
 */
object Schedule {
    private const val LATE = 10 * 60L // how late the scheduled work may be before the alarm steps in
    private const val RETRY = 15 * 60L

    fun start(context: Context, replace: Boolean = false) {
        val store = Store(context)
        if (store.place == null) return
        val work = WorkManager.getInstance(context)
        work.enqueueUniquePeriodicWork(
            "refresh", if (replace) ExistingPeriodicWorkPolicy.CANCEL_AND_REENQUEUE else ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<RefreshWorker>(store.everyMinutes.toLong(), TimeUnit.MINUTES)
                .setInitialDelay(store.everyMinutes.toLong(), TimeUnit.MINUTES)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build(),
        )
        // Moves the Sun and Moon, and marks old data. No network.
        work.enqueueUniquePeriodicWork(
            "strip", ExistingPeriodicWorkPolicy.KEEP, PeriodicWorkRequestBuilder<StripWorker>(30, TimeUnit.MINUTES).build(),
        )
        setBackup(context, true)
    }

    /** True if the last good refresh is due again. Five minutes early still counts as on time. */
    fun due(context: Context, now: Long = Refresher.now()): Boolean = Store(context).let { now - it.updatedAt >= it.everyMinutes * 60 - 300 }

    fun setBackup(context: Context, lastOneWorked: Boolean) {
        val store = Store(context)
        val now = Refresher.now()
        val planned = store.updatedAt + store.everyMinutes * 60 + LATE
        val at = if (lastOneWorked) maxOf(planned, now + 60) else now + RETRY
        val alarm = context.getSystemService(AlarmManager::class.java)
        alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at * 1000, intent(context))
    }

    private fun intent(context: Context) = PendingIntent.getBroadcast(
        context, 1, Intent(context, AlarmReceiver::class.java).setAction("backup"),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
}

class RefreshWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        // The alarm or a tap may have been first.
        if (Schedule.due(applicationContext)) Refresher.refresh(applicationContext, Trigger.AUTO) else Refresher.redraw(applicationContext)
        return Result.success() // a failure is retried by the alarm, 15 minutes later
    }
}

class StripWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        Refresher.redraw(applicationContext)
        return Result.success()
    }
}

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext
        if (Store(app).place == null) return
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
            try {
                if (intent.action != "backup") Schedule.start(app) // after a restart or an update
                if (Schedule.due(app)) Refresher.refresh(app, Trigger.BACKUP) else { Schedule.setBackup(app, true); Refresher.redraw(app) }
            } finally { pending.finish() }
        }
    }
}
