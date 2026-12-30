package app.chevino.core.domain

import kotlinx.coroutines.flow.first
import javax.inject.Inject

/** Date del promemoria (epoch millis), solo di questo telefono. */
data class BackupReminderDates(
    /** Da quando si conta il mese: primo controllo, ultimo backup o ultimo "Più tardi". */
    val since: Long? = null,
    /** Ultima notifica mostrata. */
    val notifiedAt: Long? = null,
)

interface BackupReminderStore {
    suspend fun dates(): BackupReminderDates

    /** Il mese ricomincia da [now]. */
    suspend fun restart(now: Long)

    suspend fun notified(now: Long)
}

/**
 * Una volta al mese ricorda di salvare un backup: con un messaggio all'apertura dell'app, o con una
 * notifica se l'app è chiusa. La notifica non fa ripartire il mese: chi la ignora trova il messaggio
 * quando riapre l'app.
 */
class BackupReminder @Inject constructor(
    private val store: BackupReminderStore,
    private val wines: WineRepository,
) {
    /** true se è passato un mese dall'ultimo backup o rinvio, e c'è qualcosa da salvare. */
    suspend fun isDue(now: Long = System.currentTimeMillis()): Boolean {
        if (wines.observeSummaries().first().isEmpty()) return false
        val since = store.dates().since
        // Primo controllo, o data del telefono riportata indietro: si comincia a contare adesso.
        if (since == null || since > now) {
            store.restart(now)
            return false
        }
        return now - since >= MONTH
    }

    /** Come [isDue], ma al massimo una notifica al mese. */
    suspend fun shouldNotify(now: Long = System.currentTimeMillis()): Boolean {
        if (!isDue(now)) return false
        val last = store.dates().notifiedAt ?: return true
        return last > now || now - last >= MONTH
    }

    suspend fun notified(now: Long = System.currentTimeMillis()) = store.notified(now)

    /** L'utente ha visto il promemoria: se ne riparla tra un mese. */
    suspend fun snooze(now: Long = System.currentTimeMillis()) = store.restart(now)

    companion object {
        const val MONTH = 30L * 24 * 60 * 60 * 1000
    }
}
