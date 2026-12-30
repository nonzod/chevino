package app.chevino.label

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import app.chevino.MainActivity
import app.chevino.R
import app.chevino.core.model.WineId
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/** Notifiche della lettura in background: una fissa mentre l'AI lavora, una per ogni vino finito. */
@Singleton
class LabelNotifications @Inject constructor(@ApplicationContext private val context: Context) {
    private val manager = context.getSystemService(NotificationManager::class.java)

    private fun channel(id: String, name: Int, importance: Int): String {
        manager.createNotificationChannel(NotificationChannel(id, context.getString(name), importance))
        return id
    }

    fun reading(): Notification =
        NotificationCompat.Builder(context, channel("label-reading", R.string.label_channel_reading, NotificationManager.IMPORTANCE_LOW))
            .setSmallIcon(R.drawable.ic_stat_glass)
            .setContentTitle(context.getString(R.string.label_reading_title))
            .setContentText(context.getString(R.string.label_reading_text))
            .setProgress(0, 0, true)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(open(null))
            .build()

    fun done(reading: BackgroundReading) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val wine = reading.wine
        val text = when (val n = reading.corrections) {
            null -> context.getString(R.string.label_done_failed)
            0 -> context.getString(R.string.label_done_confirmed)
            else -> context.resources.getQuantityString(R.plurals.label_done_corrections, n, n)
        }
        val name = listOf(wine.producer, wine.name).filter { it.isNotBlank() }.joinToString(" · ")
        val channel = channel("label-done", R.string.label_channel_done, NotificationManager.IMPORTANCE_DEFAULT)
        val notification = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_stat_glass)
            .setContentTitle(context.getString(if (reading.corrections == null) R.string.label_failed_title else R.string.label_done_title, name))
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .setContentIntent(open(wine.id))
            .setGroup(GROUP)
            .setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_CHILDREN)
            .build()
        manager.notify(wine.id.value, DONE_ID, notification)
        // Senza un gruppo nostro Android ne crea uno che, toccato, apre l'elenco dei vini e cancella tutto.
        // Questo apre l'elenco lasciando le notifiche; con la freccia si espande e si sceglie il vino.
        val summary = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_stat_glass)
            .setContentTitle(context.getString(R.string.label_channel_done))
            .setGroup(GROUP)
            .setGroupSummary(true)
            .setContentIntent(open(null))
            .setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_CHILDREN)
            .build()
        manager.notify(SUMMARY_ID, summary)
    }

    /** Correzioni già gestite dalla scheda del vino. */
    fun cancel(wineId: WineId) {
        manager.cancel(wineId.value, DONE_ID)
        // Tolta l'ultima, il riepilogo resterebbe da solo.
        if (manager.activeNotifications.none { it.id == DONE_ID && it.tag != wineId.value }) manager.cancel(SUMMARY_ID)
    }

    private fun open(wineId: WineId?): PendingIntent {
        val intent = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        // L'indirizzo distingue anche gli intent tra loro: gli extra da soli non bastano.
        if (wineId != null) intent.data = Uri.Builder().scheme(SCHEME).authority("wine").appendPath(wineId.value).build()
        return PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    companion object {
        const val READING_ID = 7002
        private const val DONE_ID = 7003
        private const val SUMMARY_ID = 7004
        private const val GROUP = "label-done"
        private const val SCHEME = "chevino"

        /** Il vino da aprire, se [intent] viene da una notifica. */
        fun wineFrom(intent: Intent?): WineId? =
            intent?.data?.takeIf { it.scheme == SCHEME }?.lastPathSegment?.let(::WineId)
    }
}
