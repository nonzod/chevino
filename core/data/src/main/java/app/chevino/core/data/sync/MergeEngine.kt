package app.chevino.core.data.sync

import androidx.room.withTransaction
import app.chevino.core.data.ChangeClock
import app.chevino.core.data.db.CellarEntity
import app.chevino.core.data.db.ChevinoDatabase
import app.chevino.core.data.db.RackEntity
import app.chevino.core.data.db.SyncDao
import app.chevino.core.data.db.TastingEntity
import app.chevino.core.data.db.UserEntity
import app.chevino.core.model.Hlc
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
    fun acceptTasting(local: TastingEntity?, incoming: TastingEntity): Boolean =
        (local == null || local.authorId == incoming.authorId) && newer(local?.updatedAt, incoming.updatedAt)

    /** La propria riga utente la scrive solo questo telefono. */
    fun acceptUser(local: UserEntity?, incoming: UserEntity, selfId: String): Boolean =
        incoming.id != selfId && newer(local?.updatedAt, incoming.updatedAt)

    /** Cantine personali altrui non entrano mai; le proprie sì (ripristino da backup). */
    fun acceptCellar(local: CellarEntity?, incoming: CellarEntity, selfId: String): Boolean =
        (incoming.shared || incoming.createdBy == selfId) && newer(local?.updatedAt, incoming.updatedAt)

    /** Un portabottiglie non cambia mai cantina: versioni con cantina diversa vengono scartate. */
    fun acceptRack(local: RackEntity?, incoming: RackEntity): Boolean =
        (local == null || local.cellarId == incoming.cellarId) && newer(local?.updatedAt, incoming.updatedAt)
}

@Singleton
class MergeEngine @Inject constructor(
    private val db: ChevinoDatabase,
    private val dao: SyncDao,
    private val clock: ChangeClock,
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
            // I movimenti vanno solo a chi è ancora membro; al membro rimosso arriva solo il tombstone.
            val activeFor = if (peerUserId == null) cellarIds else members
                .filter { it.userId == peerUserId && !it.deleted && it.cellarId in cellarIds }
                .map { it.cellarId }.toSet()
            SyncBundle(
                fromUserId = self,
                createdAt = System.currentTimeMillis(),
                users = dao.users().map { it.copy(lastSyncAt = null) },
                wines = dao.wines(),
                vintages = dao.vintages(),
                photos = dao.photos().map { it.copy(embedding = null) },
                tastings = dao.tastings(),
                descriptors = dao.customDescriptors(),
                cellars = cellars,
                members = members.filter { it.cellarId in cellarIds },
                movements = dao.movements().filter { it.cellarId in activeFor },
                racks = dao.racks().filter { it.cellarId in activeFor },
            )
        }
    }

    /** Applica un pacchetto ricevuto. Idempotente: applicarlo due volte non cambia nulla. */
    suspend fun apply(bundle: SyncBundle): MergeStats {
        val self = clock.selfId()
        // L'orologio locale deve superare tutto ciò che ha visto, così le prossime modifiche vincono.
        bundle.maxHlc()?.let { runCatching { clock.receive(Hlc.decode(it)) } }

        return db.withTransaction {
            val users = bundle.users.filterNewer(chunked(bundle.users.ids(), dao::usersById).byId()) { l, i ->
                MergeRules.acceptUser(l, i, self)
            }.map { it.copy(isSelf = false, lastSyncAt = null) }
            dao.upsertUsers(preserveLastSync(users))

            val wines = bundle.wines.filterNewer(chunked(bundle.wines.ids(), dao::winesById).byId()) { l, i -> MergeRules.newer(l?.updatedAt, i.updatedAt) }
            dao.upsertWines(wines)

            val vintages = bundle.vintages.filterNewer(chunked(bundle.vintages.ids(), dao::vintagesById).byId()) { l, i -> MergeRules.newer(l?.updatedAt, i.updatedAt) }
            dao.upsertVintages(vintages)

            val photos = bundle.photos.filterNewer(chunked(bundle.photos.ids(), dao::photosById).byId()) { l, i -> MergeRules.newer(l?.updatedAt, i.updatedAt) }
            val keptEmbeddings = chunked(photos.map { it.id }, dao::embeddings).associate { it.id to it.embedding }
            dao.upsertPhotos(photos.map { it.copy(embedding = keptEmbeddings[it.id]) })

            val tastings = bundle.tastings.filterNewer(chunked(bundle.tastings.ids(), dao::tastingsById).byId()) { l, i -> MergeRules.acceptTasting(l, i) }
            dao.upsertTastings(tastings)

            val descriptors = bundle.descriptors.filter { !it.predefined }
                .filterNewer(chunked(bundle.descriptors.ids(), dao::descriptorsById).byId()) { l, i -> MergeRules.newer(l?.updatedAt, i.updatedAt) }
            dao.upsertDescriptors(descriptors)

            val cellars = bundle.cellars.filterNewer(chunked(bundle.cellars.ids(), dao::cellarsById).byId()) { l, i -> MergeRules.acceptCellar(l, i, self) }
            dao.upsertCellars(cellars)

            // Membri e movimenti solo per cantine che esistono qui (accettate ora o già presenti).
            val knownCellars = chunked(
                (bundle.members.map { it.cellarId } + bundle.movements.map { it.cellarId } + bundle.racks.map { it.cellarId }).distinct(),
                dao::cellarsById,
            )
                .map { it.id }.toSet()
            val members = bundle.members.filter { it.cellarId in knownCellars }
                .filterNewer(chunked(bundle.members.ids(), dao::membersById).byId()) { l, i -> MergeRules.newer(l?.updatedAt, i.updatedAt) }
            dao.upsertMembers(members)

            val movements = bundle.movements.filter { it.cellarId in knownCellars }
                .filterNewer(chunked(bundle.movements.ids(), dao::movementsById).byId()) { l, i -> MergeRules.newer(l?.updatedAt, i.updatedAt) }
            dao.upsertMovements(movements)

            val racks = bundle.racks.filter { it.cellarId in knownCellars }
                .filterNewer(chunked(bundle.racks.ids(), dao::racksById).byId()) { l, i -> MergeRules.acceptRack(l, i) }
            dao.upsertRacks(racks)

            MergeStats(
                wines = wines.size, vintages = vintages.size, tastings = tastings.size, photos = photos.size,
                cellars = cellars.size, movements = movements.size, racks = racks.size,
                other = users.size + descriptors.size + members.size,
            )
        }
    }

    private suspend fun preserveLastSync(users: List<UserEntity>): List<UserEntity> {
        val local = chunked(users.map { it.id }, dao::usersById).associate { it.id to it.lastSyncAt }
        return users.map { it.copy(lastSyncAt = local[it.id]) }
    }

    private fun SyncBundle.maxHlc(): String? = sequenceOf(
        users.map { it.updatedAt }, wines.map { it.updatedAt }, vintages.map { it.updatedAt },
        photos.map { it.updatedAt }, tastings.map { it.updatedAt }, descriptors.map { it.updatedAt },
        cellars.map { it.updatedAt }, members.map { it.updatedAt }, movements.map { it.updatedAt },
        racks.map { it.updatedAt },
    ).flatten().filter { it.count { c -> c == '-' } >= 2 }.maxOrNull()
}


private inline fun <T> List<T>.filterNewer(local: Map<String, T>, accept: (T?, T) -> Boolean): List<T> where T : Any =
    filter { accept(local[idOf(it)], it) }

/** SQLite accetta al massimo 999 parametri: le query IN si fanno a blocchi. */
private suspend fun <T> chunked(ids: List<String>, fetch: suspend (List<String>) -> List<T>): List<T> =
    ids.chunked(500).flatMap { fetch(it) }

private fun <T : Any> List<T>.ids(): List<String> = map(::idOf).distinct()
private fun <T : Any> List<T>.byId(): Map<String, T> = associateBy(::idOf)

private fun idOf(item: Any): String = when (item) {
    is UserEntity -> item.id
    is app.chevino.core.data.db.WineEntity -> item.id
    is app.chevino.core.data.db.VintageEntity -> item.id
    is app.chevino.core.data.db.PhotoEntity -> item.id
    is TastingEntity -> item.id
    is app.chevino.core.data.db.DescriptorEntity -> item.id
    is CellarEntity -> item.id
    is app.chevino.core.data.db.CellarMemberEntity -> item.id
    is app.chevino.core.data.db.CellarMovementEntity -> item.id
    is app.chevino.core.data.db.RackEntity -> item.id
    else -> error("Tipo non sincronizzabile: ${item::class}")
}
