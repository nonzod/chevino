package app.chevino.core.data.sync

import androidx.room.withTransaction
import app.chevino.core.common.DefaultDispatcher
import app.chevino.core.common.Similarity
import app.chevino.core.data.ChangeClock
import app.chevino.core.data.db.ChevinoDatabase
import app.chevino.core.data.db.SyncDao
import app.chevino.core.data.db.WineEntity
import app.chevino.core.data.db.toDomain
import app.chevino.core.domain.DuplicatesRepository
import app.chevino.core.model.DuplicatePair
import app.chevino.core.model.TextNorm
import app.chevino.core.model.WineId
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Trova e unisce vini doppi (lo stesso vino inserito da due persone prima di sincronizzarsi).
 * Il vino che resta è sempre quello con l'id minore: così due telefoni che uniscono la stessa
 * coppia arrivano allo stesso risultato senza accordarsi.
 */
@Singleton
class DuplicatesRepositoryImpl @Inject constructor(
    private val db: ChevinoDatabase,
    private val dao: SyncDao,
    private val repair: MergedWineRepair,
    @DefaultDispatcher private val compute: CoroutineDispatcher,
) : DuplicatesRepository {
    override suspend fun find(): List<DuplicatePair> {
        val wines = dao.wines().filter { !it.deleted && it.mergedInto == null }
        return withContext(compute) {
            Duplicates.findIn(wines).map { DuplicatePair(it.keep.toDomain(), it.drop.toDomain(), it.similarity) }
        }
    }

    override suspend fun merge(keep: WineId, drop: WineId): WineId? = db.withTransaction {
        val active = dao.winesById(listOf(keep.value, drop.value)).filter { !it.deleted && it.mergedInto == null }.associateBy { it.id }
        val preferred = active[keep.value] ?: return@withTransaction null
        val other = active[drop.value]?.takeIf { it.id != preferred.id } ?: return@withTransaction null
        val (targetId, redirectId) = Duplicates.ordered(preferred.id, other.id)

        val target = active.getValue(targetId)
        val merged = Duplicates.combine(target, preferred, other)
        if (merged != target) dao.upsertWines(listOf(merged.copy(updatedAt = repair.clock.next())))
        dao.upsertWines(listOf(active.getValue(redirectId).copy(mergedInto = targetId, updatedAt = repair.clock.next())))
        repair.run()
        WineId(targetId)
    }
}

/**
 * Sposta sul vino che resta tutto ciò che è ancora legato a un vino unito ([WineEntity.mergedInto]):
 * annate, foto, bevute e bottiglie. Serve dopo un'unione e dopo ogni sync, perché un amico può
 * aver aggiunto qualcosa al doppione prima di ricevere l'unione: senza questo passo diventerebbe
 * invisibile. Idempotente; va chiamata dentro una transazione.
 */
@Singleton
class MergedWineRepair @Inject constructor(
    private val dao: SyncDao,
    internal val clock: ChangeClock,
) {
    suspend fun run() {
        val wines = dao.wines().associateBy { it.id }
        val target = { wineId: String -> finalTarget(wineId, wines) }
        if (wines.values.none { it.mergedInto != null }) return

        val vintages = dao.vintages()
        val activeByWineYear = vintages.filter { !it.deleted && target(it.wineId) == null }
            .associateBy { it.wineId to it.year }.toMutableMap()
        val tastings = dao.tastings().filter { !it.deleted }
        val movements = dao.movements().filter { !it.deleted }
        val photos = dao.photos().filter { !it.deleted }

        suspend fun moveChildren(from: String, to: String) {
            dao.upsertTastings(tastings.filter { it.vintageId == from }.map { it.copy(vintageId = to, updatedAt = clock.next()) })
            dao.upsertMovements(movements.filter { it.vintageId == from }.map { it.copy(vintageId = to, updatedAt = clock.next()) })
            dao.upsertPhotos(photos.filter { it.vintageId == from }.map { it.copy(vintageId = to, updatedAt = clock.next()) })
        }

        for (v in vintages) {
            val keep = target(v.wineId) ?: continue
            val same = activeByWineYear[keep to v.year]
            when {
                // Annata ancora attiva del doppione: passa al vino che resta, o confluisce nella stessa annata.
                !v.deleted && same == null -> {
                    val moved = v.copy(wineId = keep, updatedAt = clock.next())
                    dao.upsertVintages(listOf(moved))
                    activeByWineYear[keep to v.year] = moved
                }
                !v.deleted && same != null -> {
                    moveChildren(v.id, same.id)
                    dao.upsertVintages(listOf(v.copy(deleted = true, updatedAt = clock.next())))
                }
                // Annata già confluita: ciò che le è arrivato dopo va all'annata che l'ha assorbita.
                same != null -> moveChildren(v.id, same.id)
            }
        }
        dao.upsertPhotos(
            dao.photos().filter { !it.deleted }.mapNotNull { p ->
                target(p.wineId)?.let { p.copy(wineId = it, updatedAt = clock.next()) }
            },
        )
    }

    /** Vino finale della catena di unioni partendo da [wineId]; null se [wineId] non è unito. */
    private fun finalTarget(wineId: String, wines: Map<String, WineEntity>): String? {
        var current = wines[wineId]?.mergedInto ?: return null
        repeat(MAX_HOPS) {
            val next = wines[current]?.mergedInto ?: return current
            if (next == wineId) return null
            current = next
        }
        return null
    }

    private companion object {
        const val MAX_HOPS = 16
    }
}

/** Ricerca dei doppioni: funzioni pure, testabili da sole. */
object Duplicates {
    const val THRESHOLD = 0.92

    data class Candidate(val keep: WineEntity, val drop: WineEntity, val similarity: Double)

    fun ordered(a: String, b: String) = if (a <= b) a to b else b to a

    /** [target] con i dati di [preferred], completati con quelli di [other] dove mancano; le note si tengono entrambe. */
    fun combine(target: WineEntity, preferred: WineEntity, other: WineEntity): WineEntity {
        fun text(field: (WineEntity) -> String) = field(preferred).ifBlank { field(other) }
        return target.copy(
            producer = text { it.producer }, name = text { it.name }, denomination = text { it.denomination },
            region = text { it.region }, country = text { it.country }, grapes = text { it.grapes },
            color = preferred.color ?: other.color, style = preferred.style ?: other.style,
            notes = listOf(preferred.notes, other.notes).filter { it.isNotBlank() }.distinct().joinToString("\n\n"),
        )
    }

    fun findIn(wines: List<WineEntity>): List<Candidate> {
        val keyed = wines.map { it to TextNorm.key("${it.producer} ${it.name}") }.filter { it.second.isNotBlank() }
        val out = mutableListOf<Candidate>()
        for (i in keyed.indices) for (j in i + 1 until keyed.size) {
            val (a, ka) = keyed[i]
            val (b, kb) = keyed[j]
            if (a.denomination.isNotBlank() && b.denomination.isNotBlank() &&
                TextNorm.key(a.denomination) != TextNorm.key(b.denomination)
            ) continue
            val sim = Similarity.jaroWinkler(ka, kb)
            if (sim >= THRESHOLD) {
                val (keep, drop) = if (a.id <= b.id) a to b else b to a
                out += Candidate(keep, drop, sim)
            }
        }
        return out.sortedByDescending { it.similarity }
    }
}
