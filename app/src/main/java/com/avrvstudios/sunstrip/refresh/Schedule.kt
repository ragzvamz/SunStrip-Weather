package com.avrvstudios.sunstrip.refresh

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.avrvstudios.sunstrip.data.Outcome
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
    private const val RETRY = 30 * 60L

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
        val wanted = if (lastOneWorked) maxOf(planned, now + 60) else now + RETRY
        // Android may deliver this alarm late by up to 75% of the wait. So wait only 57% of the
        // time: even the latest delivery is then on time. An early one just sets the next step.
        val at = now + maxOf(60, ((wanted - now) / 1.75).toLong())
        val alarm = context.getSystemService(AlarmManager::class.java)
        alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at * 1000, intent(context))
    }

    /**
     * Waits for internet, then refreshes. In deep sleep Android blocks the internet for every
     * ordinary app, so this is what brings the widget up to date when the phone is picked up.
     */
    fun whenOnline(context: Context) {
        WorkManager.getInstance(context).enqueueUniqueWork(
            "catch-up", ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<RefreshWorker>().setInitialDelay(5, TimeUnit.SECONDS).addTag(CATCH_UP)
                .setBackoffCriteria(BackoffPolicy.LINEAR, 15, TimeUnit.SECONDS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build(),
        )
    }
    const val CATCH_UP = "catch-up"

    private fun intent(context: Context) = PendingIntent.getBroadcast(
        context, 1, Intent(context, AlarmReceiver::class.java).setAction("backup"),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
}

class RefreshWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        // The alarm or a tap may have been first.
        val catchUp = Schedule.CATCH_UP in tags
        if (!Schedule.due(applicationContext)) { Refresher.redraw(applicationContext); return Result.success() }
        val outcome = Refresher.refresh(applicationContext, Trigger.AUTO, catchUp = !catchUp)
        // Null means that another refresh is running, which may still fail.
        return if (catchUp && (outcome == null || outcome == Outcome.OFFLINE) && runAttemptCount < 20) Result.retry() else Result.success()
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
                // Set first, so that the chain goes on even if Android stops the app half way.
                Schedule.setBackup(app, !Schedule.due(app))
                if (intent.action != "backup") Schedule.start(app) // after a restart or an update
                if (Schedule.due(app)) Refresher.refresh(app, Trigger.BACKUP) else Refresher.redraw(app)
            } finally { pending.finish() }
        }
    }
}
