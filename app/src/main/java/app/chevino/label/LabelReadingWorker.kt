package app.chevino.label

import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import android.util.Log
import androidx.work.BackoffPolicy
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkRequest
import androidx.work.WorkerParameters
import app.chevino.core.common.runCatchingCancellable
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/** Avvia la lettura delle etichette in coda. */
fun interface LabelReadingScheduler {
    fun start()
}

/**
 * Legge con l'AI le etichette in coda, una alla volta, anche con l'app chiusa. In primo piano (con
 * notifica) perché ai lavori in background Android concede solo i core lenti.
 */
class LabelReadingWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Dependencies {
        fun reader(): BackgroundLabelReader
        fun notifications(): LabelNotifications
    }

    private val deps by lazy { EntryPointAccessors.fromApplication(applicationContext, Dependencies::class.java) }

    override suspend fun doWork(): Result {
        // Dopo una chiusura forzata il processo riparte ad app chiusa: Android nega il primo piano e dopo pochi
        // secondi congela il processo. Rimandando, il lavoro riparte in un job di sistema, che non viene
        // congelato; lì il primo piano può essere ancora negato, ma si legge lo stesso, più piano.
        val foreground = runCatchingCancellable { setForeground(getForegroundInfo()) }
        if (foreground.isFailure && postponed.compareAndSet(false, true)) {
            Log.w(TAG, "primo piano negato, lettura rimandata: ${foreground.exceptionOrNull()?.message}")
            return Result.retry()
        }
        while (true) {
            val reading = deps.reader().readNext() ?: return Result.success()
            deps.notifications().done(reading)
        }
    }

    override suspend fun getForegroundInfo(): ForegroundInfo {
        val notification = deps.notifications().reading()
        return if (Build.VERSION.SDK_INT >= 29) {
            ForegroundInfo(LabelNotifications.READING_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(LabelNotifications.READING_ID, notification)
        }
    }

    companion object {
        private const val TAG = "ChevinoAI"
        private const val WORK = "label-reading"

        /** Lettura già rimandata da quando è partito il processo: la volta dopo si legge comunque. */
        private val postponed = AtomicBoolean(false)

        /** In coda a quello in corso: un'etichetta aggiunta mentre il precedente finisce non resta indietro. */
        fun start(context: Context) {
            val request = OneTimeWorkRequestBuilder<LabelReadingWorker>()
                .setBackoffCriteria(BackoffPolicy.LINEAR, WorkRequest.MIN_BACKOFF_MILLIS, TimeUnit.MILLISECONDS)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(WORK, ExistingWorkPolicy.APPEND_OR_REPLACE, request)
        }
    }
}
