package app.chevino.core.data.repo

import app.chevino.core.data.ChangeClock
import app.chevino.core.data.db.TastingDao
import app.chevino.core.data.db.TastingEntity
import app.chevino.core.data.db.toDomain
import app.chevino.core.domain.TastingRepository
import app.chevino.core.model.Ids
import app.chevino.core.model.Outcome
import app.chevino.core.model.Tasting
import app.chevino.core.model.TastingDraft
import app.chevino.core.model.TastingEntry
import app.chevino.core.model.TastingError
import app.chevino.core.model.TastingId
import app.chevino.core.model.WineId
import app.chevino.core.model.asFailure
import app.chevino.core.model.asSuccess
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class TastingRepositoryImpl @Inject constructor(
    private val dao: TastingDao,
    private val clock: ChangeClock,
) : TastingRepository {
    override fun observeForWine(wineId: WineId): Flow<List<TastingEntry>> =
        dao.observeForWine(wineId.value).map { list -> list.map { it.toDomain() } }

    override suspend fun get(id: TastingId): Tasting? = dao.get(id.value)?.takeIf { !it.deleted }?.toDomain()

    override suspend fun isMine(tasting: Tasting): Boolean = tasting.authorId.value == clock.selfId()

    override fun newId(): TastingId = TastingId(Ids.newId())

    /**
     * Salvare due volte con lo stesso [newId] aggiorna la stessa bevuta invece di crearne due:
     * un nuovo tentativo dopo un errore non produce doppioni.
     */
    override suspend fun save(id: TastingId?, draft: TastingDraft, newId: TastingId?): Outcome<TastingError, TastingId> {
        val self = clock.selfId()
        val targetId = (id ?: newId)?.value
        val existing = targetId?.let { dao.get(it) }
        if (existing != null && existing.authorId != self) return TastingError.NotAuthor.asFailure()
        val t = TastingEntity(
            id = targetId ?: Ids.newId(),
            vintageId = draft.vintageId.value,
            authorId = self,
            date = draft.date.toEpochDay(),
            ratingHalves = draft.rating.halves,
            review = draft.review.trim(),
            place = draft.place.trim(),
            descriptorIds = draft.descriptorIds.map { it.value }.sorted(),
            updatedAt = clock.next(),
        )
        dao.upsert(t)
        return TastingId(t.id).asSuccess()
    }

    override suspend fun delete(id: TastingId): Outcome<TastingError, Tasting> {
        val t = dao.get(id.value)?.takeIf { !it.deleted } ?: return TastingError.NotFound.asFailure()
        if (t.authorId != clock.selfId()) return TastingError.NotAuthor.asFailure()
        dao.upsert(t.copy(deleted = true, updatedAt = clock.next()))
        return t.toDomain().asSuccess()
    }
}
