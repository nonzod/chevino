package app.chevino.core.data.sync

import android.util.Log
import androidx.room.withTransaction
import app.chevino.core.data.ChangeClock
import app.chevino.core.data.db.CellarEntity
import app.chevino.core.data.db.ChevinoDatabase
import app.chevino.core.data.db.SyncDao
import app.chevino.core.data.sync.wire.CellarRecord
import app.chevino.core.data.sync.wire.RackRecord
import app.chevino.core.data.sync.wire.TastingRecord
import app.chevino.core.data.sync.wire.UserRecord
import app.chevino.core.data.sync.wire.WireRecord
import app.chevino.core.data.sync.wire.toEntity
import app.chevino.core.data.sync.wire.toRecord
import app.chevino.core.model.Hlc
import app.chevino.core.model.MergeStats
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Regole del merge, separate dall'accesso al DB per poterle testare da sole.
 * Tutte producono lo stesso risultato in qualunque ordine arrivino i dati (LWW con HLC).
 */
object MergeRules {
    /** Last-writer-wins: vince l'HLC più alto; a parità resta il locale (idempotente). */
    fun newer(localUpdatedAt: String?, incomingUpdatedAt: String): Boolean =
        localUpdatedAt == null || incomingUpdatedAt > localUpdatedAt

    /** Una bevuta non cambia mai autore: versioni con autore diverso vengono scartate. */
    fun acceptTasting(localAuthorId: String?, incoming: TastingRecord): Boolean =
        localAuthorId == null || localAuthorId == incoming.authorId

    /** La propria riga utente la scrive solo questo telefono. */
    fun acceptUser(incoming: UserRecord, selfId: String): Boolean = incoming.id != selfId

    /** Cantine personali altrui non entrano mai; le proprie sì (ripristino da backup). */
    fun acceptCellar(incoming: CellarRecord, selfId: String): Boolean = incoming.shared || incoming.createdBy == selfId

    /**
     * Una cantina personale su questo telefono non riceve nulla dagli altri: chi ne era membro può non
     * sapere ancora di essere stato tolto e mandarne una versione vecchia.
     */
    fun closedTo(cellar: CellarEntity, fromUserId: String, selfId: String): Boolean = !cellar.shared && fromUserId != selfId

    /** Un portabottiglie non cambia mai cantina: versioni con cantina diversa vengono scartate. */
    fun acceptRack(localCellarId: String?, incoming: RackRecord): Boolean =
        localCellarId == null || localCellarId == incoming.cellarId
}

/**
 * Esporta i dati per un amico (o per un backup) e applica quelli ricevuti, con le regole di [MergeRules].
 * Lavora sul formato del sync ([SyncBundle]), indipendente dallo schema del database.
 */
@Singleton
class MergeEngine @Inject constructor(
    private val db: ChevinoDatabase,
    private val dao: SyncDao,
    private val clock: ChangeClock,
    private val repair: MergedWineRepair,
) {
    /**
     * Esporta i dati. [peerUserId] = l'amico a cui vanno: delle cantine riceve solo quelle condivise
     * di cui è (o era) membro. [peerUserId] null = backup completo, cantine personali incluse.
     */
    suspend fun export(peerUserId: String?): SyncBundle {
        val self = clock.selfId()
        return db.withTransaction {
            val members = dao.members()
            val cellars = dao.cellars().filter { c ->
                if (peerUserId == null) true
                else c.shared && members.any { it.cellarId == c.id && it.userId == peerUserId }
            }
            val cellarIds = cellars.map { it.id }.toSet()
            // Tornata personale dopo aver tolto l'amico: gli arriva solo che non è più membro, così non la vede più.
            val personalIds = dao.cellars().filter { !it.shared }.map { it.id }.toSet()
            val removals = members.filter { it.cellarId !in cellarIds && it.cellarId in personalIds && it.userId == peerUserId && it.deleted }
            // I movimenti vanno solo a chi è ancora membro; al membro rimosso arriva solo il tombstone.
            val activeFor = if (peerUserId == null) cellarIds else members
                .filter { it.userId == peerUserId && !it.deleted && it.cellarId in cellarIds }
                .map { it.cellarId }.toSet()
            SyncBundle(
                fromUserId = self,
                createdAt = System.currentTimeMillis(),
                users = dao.users().map { it.toRecord() },
                wines = dao.wines().map { it.toRecord() },
                vintages = dao.vintages().map { it.toRecord() },
                photos = dao.photos().map { it.toRecord() },
                tastings = dao.tastings().map { it.toRecord() },
                descriptors = dao.customDescriptors().map { it.toRecord() },
                cellars = cellars.map { it.toRecord() },
                members = (members.filter { it.cellarId in cellarIds } + removals).map { it.toRecord() },
                movements = dao.movements().filter { it.cellarId in activeFor }.map { it.toRecord() },
                racks = dao.racks().filter { it.cellarId in activeFor }.map { it.toRecord() },
            )
        }
    }

    /**
     * Applica un pacchetto ricevuto, in una transazione. Idempotente: applicarlo due volte non cambia
     * nulla. I record non validi vengono scartati ([MergeStats.rejected]). [selfId]: l'utente per cui
     * si applicano le regole (diverso da quello attuale solo quando un ripristino adotta un'identità).
     */
    suspend fun apply(bundle: SyncBundle, selfId: String? = null): MergeStats =
        db.withTransaction { applyInTransaction(bundle, selfId ?: clock.selfId()) }

    /** Come [apply], da usare dentro una transazione già aperta. */
    suspend fun applyInTransaction(input: SyncBundle, self: String): MergeStats {
        val (bundle, rejected) = BundleValidator.clean(input)
        if (rejected > 0) Log.w(TAG, "scartati $rejected record non validi")
        // L'orologio locale deve superare tutto ciò che ha visto, così le prossime modifiche vincono.
        bundle.allRecords.mapNotNull { Hlc.decodeOrNull(it.updatedAt) }.maxOrNull()?.let { clock.receive(it) }

        val localUsers = chunked(bundle.users.ids(), dao::usersById).associateBy { it.id }
        val users = bundle.users.filter { MergeRules.acceptUser(it, self) && newer(localUsers[it.id]?.updatedAt, it) }
        dao.upsertUsers(users.map { it.toEntity(lastSyncAt = localUsers[it.id]?.lastSyncAt) })

        val wines = bundle.wines.newerThan(chunked(bundle.wines.ids(), dao::winesById).associate { it.id to it.updatedAt })
        dao.upsertWines(wines.map { it.toEntity() })

        val vintages = bundle.vintages.newerThan(chunked(bundle.vintages.ids(), dao::vintagesById).associate { it.id to it.updatedAt })
        dao.upsertVintages(vintages.map { it.toEntity() })

        val photos = bundle.photos.newerThan(chunked(bundle.photos.ids(), dao::photosById).associate { it.id to it.updatedAt })
        val keptEmbeddings = chunked(photos.map { it.id }, dao::embeddings).associate { it.id to it.embedding }
        dao.upsertPhotos(photos.map { it.toEntity(embedding = keptEmbeddings[it.id]) })

        val localTastings = chunked(bundle.tastings.ids(), dao::tastingsById).associateBy { it.id }
        val tastings = bundle.tastings.filter {
            val local = localTastings[it.id]
            MergeRules.acceptTasting(local?.authorId, it) && newer(local?.updatedAt, it)
        }
        dao.upsertTastings(tastings.map { it.toEntity() })

        val descriptors = bundle.descriptors.filter { !it.predefined }
            .newerThan(chunked(bundle.descriptors.ids(), dao::descriptorsById).associate { it.id to it.updatedAt })
        dao.upsertDescriptors(descriptors.map { it.toEntity() })

        val localCellars = chunked(bundle.cellars.ids(), dao::cellarsById).associateBy { it.id }
        val cellars = bundle.cellars.filter { c ->
            MergeRules.acceptCellar(c, self) && localCellars[c.id]?.let { MergeRules.closedTo(it, bundle.fromUserId, self) } != true
        }.newerThan(localCellars.mapValues { it.value.updatedAt })
        dao.upsertCellars(cellars.map { it.toEntity() })

        // Membri, movimenti e portabottiglie solo per cantine che esistono qui (accettate ora o già presenti).
        val knownCellars = chunked(
            (bundle.members.map { it.cellarId } + bundle.movements.map { it.cellarId } + bundle.racks.map { it.cellarId }).distinct(),
            dao::cellarsById,
        ).filterNot { MergeRules.closedTo(it, bundle.fromUserId, self) }.map { it.id }.toSet()

        val members = bundle.members.filter { it.cellarId in knownCellars }
            .newerThan(chunked(bundle.members.ids(), dao::membersById).associate { it.id to it.updatedAt })
        dao.upsertMembers(members.map { it.toEntity() })

        val movements = bundle.movements.filter { it.cellarId in knownCellars }
            .newerThan(chunked(bundle.movements.ids(), dao::movementsById).associate { it.id to it.updatedAt })
        dao.upsertMovements(movements.map { it.toEntity() })

        val localRacks = chunked(bundle.racks.ids(), dao::racksById).associateBy { it.id }
        val racks = bundle.racks.filter {
            val local = localRacks[it.id]
            it.cellarId in knownCellars && MergeRules.acceptRack(local?.cellarId, it) && newer(local?.updatedAt, it)
        }
        dao.upsertRacks(racks.map { it.toEntity() })

        // Quello che l'amico aveva aggiunto a vini che qui risultano uniti ad altri.
        repair.run()

        return MergeStats(
            wines = wines.size, vintages = vintages.size, tastings = tastings.size, photos = photos.size,
            cellars = cellars.size, movements = movements.size, racks = racks.size,
            other = users.size + descriptors.size + members.size, rejected = rejected,
        )
    }

    private companion object {
        const val TAG = "ChevinoMerge"
    }
}

private fun newer(localUpdatedAt: String?, incoming: WireRecord) = MergeRules.newer(localUpdatedAt, incoming.updatedAt)

private fun <R : WireRecord> List<R>.newerThan(localUpdatedAt: Map<String, String>): List<R> =
    filter { newer(localUpdatedAt[it.id], it) }

private fun List<WireRecord>.ids(): List<String> = map { it.id }.distinct()

/** SQLite accetta al massimo 999 parametri: le query IN si fanno a blocchi. */
private suspend fun <T> chunked(ids: List<String>, fetch: suspend (List<String>) -> List<T>): List<T> =
    ids.chunked(500).flatMap { fetch(it) }
