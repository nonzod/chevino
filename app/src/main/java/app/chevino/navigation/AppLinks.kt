package app.chevino.navigation

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import app.chevino.MainActivity
import app.chevino.core.model.WineId

/** Indirizzi interni con cui le notifiche aprono una schermata dell'app. */
object AppLinks {
    private const val SCHEME = "chevino"
    private const val WINE = "wine"
    private const val BACKUP = "backup"

    fun wine(id: WineId): Uri = Uri.Builder().scheme(SCHEME).authority(WINE).appendPath(id.value).build()

    val backup: Uri get() = Uri.Builder().scheme(SCHEME).authority(BACKUP).build()

    /** Apre l'app su [link], o dov'era se null. L'indirizzo distingue gli intent tra loro: gli extra da soli non bastano. */
    fun open(context: Context, link: Uri?): PendingIntent {
        val intent = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .setData(link)
        return PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    /** La schermata da aprire ([WineDetailRoute] o [BackupRoute]), se [intent] viene da una notifica. */
    fun routeFrom(intent: Intent?): Any? {
        val link = intent?.data?.takeIf { it.scheme == SCHEME } ?: return null
        return when (link.authority) {
            WINE -> link.lastPathSegment?.let(::WineDetailRoute)
            BACKUP -> BackupRoute
            else -> null
        }
    }
}
