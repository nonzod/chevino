package app.chevino.reminder

import android.app.ActivityManager
import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.chevino.core.domain.BackupReminder
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import java.time.Duration
import java.time.LocalTime
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit

/** Ogni giorno controlla se è ora di ricordare il backup; ad app aperta ci pensa il messaggio in Home. */
class BackupReminderWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Dependencies {
        fun reminder(): BackupReminder
        fun notification(): BackupReminderNotification
    }

    override suspend fun doWork(): Result {
        val deps = EntryPointAccessors.fromApplication(applicationContext, Dependencies::class.java)
        if (deps.notification().allowed && !appInForeground() && deps.reminder().shouldNotify()) {
            deps.notification().show()
            deps.reminder().notified()
        }
        return Result.success()
    }

    private fun appInForeground(): Boolean {
        val info = ActivityManager.RunningAppProcessInfo().also(ActivityManager::getMyMemoryState)
        return info.importance == ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND
    }

    companion object {
        private const val WORK = "backup-reminder"

        /** Tardo pomeriggio: un'ora in cui una notifica non disturba. */
        private val TIME = LocalTime.of(18, 30)

        /** Da chiamare a ogni apertura dell'app: riporta il controllo a [TIME], che altrimenti slitta un po' ogni giorno. */
        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<BackupReminderWorker>(1, TimeUnit.DAYS)
                .setInitialDelay(delayFrom(ZonedDateTime.now()).toMillis(), TimeUnit.MILLISECONDS)
                .build()
            WorkManager.getInstance(context)
                .enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.CANCEL_AND_REENQUEUE, request)
        }

        internal fun delayFrom(now: ZonedDateTime): Duration {
            val today = now.with(TIME)
            return Duration.between(now, if (today.isAfter(now)) today else today.plusDays(1))
        }
    }
}
