package app.chevino.core.data.repo

import androidx.room.withTransaction
import app.chevino.core.data.ChangeClock
import app.chevino.core.data.db.ChevinoDatabase
import app.chevino.core.data.db.FtsQuery
import app.chevino.core.data.db.VintageEntity
import app.chevino.core.data.db.WineDao
import app.chevino.core.data.db.WineEntity
import app.chevino.core.data.db.toDomain
import app.chevino.core.domain.ScoredWine
import app.chevino.core.domain.WineRepository
import app.chevino.core.model.Ids
import app.chevino.core.model.Outcome
import app.chevino.core.model.TextNorm
import app.chevino.core.model.Vintage
import app.chevino.core.model.VintageId
import app.chevino.core.model.Wine
import app.chevino.core.model.WineDraft
import app.chevino.core.model.WineError
import app.chevino.core.model.WineId
import app.chevino.core.model.WineSummary
import app.chevino.core.model.asFailure
import app.chevino.core.model.asSuccess
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class WineRepositoryImpl @Inject constructor(
    private val db: ChevinoDatabase,
    private val dao: WineDao,
    private val clock: ChangeClock,
) : WineRepository {
    override fun observeSummaries(query: String): Flow<List<WineSummary>> {
        val rows = if (query.isBlank()) dao.observeSummaries()
        else FtsQuery.from(query)?.let(dao::observeSearch) ?: return flowOf(emptyList())
        return rows.map { list -> list.map { it.toDomain() } }
    }

    override fun observeWine(id: WineId): Flow<Wine?> =
        dao.observe(id.value).map { w -> w?.takeIf { !it.deleted && it.mergedInto == null }?.toDomain() }.distinctUntilChanged()

    override fun observeVintages(wineId: WineId): Flow<List<Vintage>> =
        dao.observeVintages(wineId.value).map { list -> list.map { it.toDomain() } }

    override suspend fun getWine(id: WineId): Wine? =
        dao.get(id.value)?.takeIf { !it.deleted && it.mergedInto == null }?.toDomain()

    /** Somiglianza = quota di parole del vino ritrovate nella bozza, più un bonus per la stessa denominazione. */
    override suspend fun findSimilar(draft: WineDraft, limit: Int, minScore: Double): List<ScoredWine> {
        val text = listOf(draft.producer, draft.name, draft.denomination).joinToString(" ")
        val match = FtsQuery.anyOf(text) ?: return emptyList()
        val wanted = significant(text)
        return dao.searchOnce(match)
            .map { w -> ScoredWine(w.toDomain(), similarity(wanted, w)) }
            .filter { it.score >= minScore }
            .sortedByDescending { it.score }
            .take(limit)
    }

    private fun significant(text: String) = TextNorm.tokens(text).filter { it.length >= MIN_TOKEN }.toSet()

    private fun similarity(wanted: Set<String>, w: WineEntity): Double {
        val own = significant("${w.producer} ${w.name}")
        if (own.isEmpty()) return 0.0
        val hit = own.count { it in wanted }
        // Denominazione uguale: piccolo bonus (stesso vino, produttori diversi restano distinti).
        val denomBonus = if (w.denomination.isNotBlank() && TextNorm.tokens(w.denomination).all { it in wanted }) DENOMINATION_BONUS else 0.0
        return hit.toDouble() / own.size + denomBonus
    }

    override suspend fun saveWine(id: WineId?, draft: WineDraft): Outcome<WineError, WineId> {
        val d = draft.normalized()
        if (!d.isValid) return WineError.MissingName.asFailure()
        val now = clock.next()
        val existing = id?.let { dao.get(it.value) }
        if (id != null && existing == null) return WineError.NotFound.asFailure()
        val wine = existing?.copy(
            producer = d.producer, name = d.name, denomination = d.denomination, region = d.region,
            country = d.country, color = d.color, style = d.style, grapes = d.grapes, notes = d.notes, updatedAt = now,
        ) ?: WineEntity(
            id = Ids.newId(), producer = d.producer, name = d.name, denomination = d.denomination,
            region = d.region, country = d.country, color = d.color, style = d.style, grapes = d.grapes, notes = d.notes,
            createdBy = clock.selfId(), updatedAt = now,
        )
        dao.upsert(wine)
        return WineId(wine.id).asSuccess()
    }

    override suspend fun deleteWine(id: WineId) {
        val wine = dao.get(id.value) ?: return
        dao.upsert(wine.copy(deleted = true, updatedAt = clock.next()))
    }

    /** Cerca e crea nella stessa transazione: due richieste vicine non producono due annate uguali. */
    override suspend fun addVintage(wineId: WineId, year: Int?): Outcome<WineError, VintageId> {
        if (year != null && year !in Vintage.YEARS) return WineError.InvalidYear(year).asFailure()
        return db.withTransaction {
            val id = dao.findVintage(wineId.value, year)?.id ?: VintageEntity(Ids.newId(), wineId.value, year, clock.selfId(), clock.next())
                .also { dao.upsertVintage(it) }.id
            VintageId(id).asSuccess()
        }
    }

    override suspend fun deleteVintage(id: VintageId) {
        val v = dao.getVintage(id.value) ?: return
        dao.upsertVintage(v.copy(deleted = true, updatedAt = clock.next()))
    }

    override suspend fun setVintageYear(id: VintageId, year: Int?): Outcome<WineError, Unit> {
        if (year != null && year !in Vintage.YEARS) return WineError.InvalidYear(year).asFailure()
        return db.withTransaction {
            val v = dao.getVintage(id.value)?.takeIf { !it.deleted } ?: return@withTransaction WineError.NotFound.asFailure()
            when {
                v.year == year -> Outcome.success()
                dao.findVintage(v.wineId, year) != null -> WineError.VintageExists(year).asFailure()
                else -> {
                    dao.upsertVintage(v.copy(year = year, updatedAt = clock.next()))
                    Outcome.success()
                }
            }
        }
    }

    private companion object {
        const val MIN_TOKEN = 3
        const val DENOMINATION_BONUS = 0.1
    }
}
