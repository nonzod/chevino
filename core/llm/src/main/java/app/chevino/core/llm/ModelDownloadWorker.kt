package app.chevino.core.llm

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import app.chevino.core.common.Hashing
import app.chevino.core.common.runCatchingCancellable
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** Scarica il modello file per file, riprendendo da dove si era fermato e verificando lo sha256. */
class ModelDownloadWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val v = VlmModel.byId(inputData.getString(KEY_VARIANT)) ?: return@withContext failure(DownloadError.Unknown)
        runCatchingCancellable { setForeground(foregroundInfo(v, 0)) }
        val dir = ModelManager.dir(applicationContext, v)
        var done = v.files.filter { ModelManager.isVerified(applicationContext, v, it) }.sumOf { it.size }
        try {
            for (f in v.files) {
                if (ModelManager.isVerified(applicationContext, v, f)) continue
                val target = File(dir, f.name)
                val part = File(dir, f.name + ".part")
                if (target.exists()) target.delete()
                fetch(v, f, part, base = done)
                if (Hashing.sha256(part) != f.sha256) {
                    part.delete()
                    return@withContext failure(DownloadError.Checksum)
                }
                if (!part.renameTo(target)) throw IOException("rename")
                File(dir, f.name + ".ok").writeText(f.sha256)
                done += f.size
            }
            Result.success()
        } catch (e: IOException) {
            // Rete caduta: si riprova più tardi, il file parziale resta.
            Log.w(TAG, "scaricamento interrotto", e)
            if (runAttemptCount < MAX_ATTEMPTS) Result.retry() else failure(DownloadError.Network)
        } catch (e: SecurityException) {
            Log.e(TAG, "scaricamento non permesso", e)
            failure(DownloadError.Storage)
        }
    }

    private fun failure(error: DownloadError) = Result.failure(workDataOf(KEY_ERROR to error.key))

    private suspend fun fetch(v: VlmVariant, f: ModelFile, part: File, base: Long) {
        var offset = part.takeIf(File::exists)?.length() ?: 0L
        if (offset > f.size) { part.delete(); offset = 0 }
        if (offset == f.size) return
        var url = URL(v.url(f))
        var conn: HttpURLConnection
        // Hugging Face reindirizza verso la CDN: si seguono i redirect a mano mantenendo il Range.
        var hops = 0
        while (true) {
            conn = (url.openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 20_000
                readTimeout = 60_000
                setRequestProperty("User-Agent", "Chevino")
                if (offset > 0) setRequestProperty("Range", "bytes=$offset-")
            }
            val code = conn.responseCode
            if (code in 300..399 && hops++ < 5) {
                url = URL(url, conn.getHeaderField("Location"))
                conn.disconnect()
                continue
            }
            break
        }
        try {
            download(v, f, conn, part, offset, base)
        } finally {
            conn.disconnect()
        }
    }

    private suspend fun download(v: VlmVariant, f: ModelFile, conn: HttpURLConnection, part: File, start: Long, base: Long) {
        var offset = start
        val code = conn.responseCode
        if (code == HttpURLConnection.HTTP_OK && offset > 0) { offset = 0 } // il server ignora il Range
        else if (code != HttpURLConnection.HTTP_PARTIAL && code != HttpURLConnection.HTTP_OK) throw IOException("HTTP $code")

        var lastReport = 0L
        conn.inputStream.use { input ->
            FileOutputStream(part, offset > 0).use { out ->
                val buf = ByteArray(256 * 1024)
                var written = offset
                while (true) {
                    coroutineContext.ensureActive()
                    val n = input.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                    written += n
                    if (written - lastReport > PROGRESS_STEP) {
                        lastReport = written
                        setProgress(workDataOf(KEY_BYTES to base + written))
                        runCatchingCancellable { setForeground(foregroundInfo(v, base + written)) }
                    }
                }
                if (written != f.size) throw IOException("incomplete")
            }
        }
    }

    private fun foregroundInfo(variant: VlmVariant, bytes: Long): ForegroundInfo {
        val nm = applicationContext.getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL, applicationContext.getString(R.string.ai_download_channel), NotificationManager.IMPORTANCE_LOW),
            )
        }
        val total = variant.totalBytes
        val notification = NotificationCompat.Builder(applicationContext, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(applicationContext.getString(R.string.ai_download_title))
            .setContentText(variant.displayName)
            .setProgress(100, (bytes * 100 / total).toInt(), bytes == 0L)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()
        return if (Build.VERSION.SDK_INT >= 29) ForegroundInfo(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        else ForegroundInfo(NOTIFICATION_ID, notification)
    }

    companion object {
        const val KEY_BYTES = "bytes"
        const val KEY_VARIANT = "variant"
        const val KEY_ERROR = "error"
        private const val CHANNEL = "ai-model"
        private const val NOTIFICATION_ID = 7001
        private const val MAX_ATTEMPTS = 8
        private const val PROGRESS_STEP = 4L * 1024 * 1024
        private const val TAG = "ChevinoModel"
    }
}
