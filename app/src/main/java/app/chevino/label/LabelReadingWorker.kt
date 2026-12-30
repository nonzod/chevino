package app.chevino.label

import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.chevino.core.common.runCatchingCancellable
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent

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
        // Se Android fa ripartire il lavoro ad app chiusa può negare il primo piano: si legge lo stesso, più piano.
        runCatchingCancellable { setForeground(getForegroundInfo()) }.onFailure { Log.w(TAG, "primo piano negato", it) }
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

        /** In coda a quello in corso: un'etichetta aggiunta mentre il precedente finisce non resta indietro. */
        fun start(context: Context) {
            WorkManager.getInstance(context)
                .enqueueUniqueWork(WORK, ExistingWorkPolicy.APPEND_OR_REPLACE, OneTimeWorkRequestBuilder<LabelReadingWorker>().build())
        }
    }
}
