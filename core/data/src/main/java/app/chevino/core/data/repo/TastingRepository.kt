package app.chevino.core.data.repo

import app.chevino.core.data.ChangeClock
import app.chevino.core.data.db.TastingDao
import app.chevino.core.data.db.TastingEntity
import app.chevino.core.data.db.TastingWithContext
import app.chevino.core.model.Ids
import app.chevino.core.model.Rating
import kotlinx.coroutines.flow.Flow
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

data class TastingDraft(
    val vintageId: String,
    val date: LocalDate = LocalDate.now(),
    val rating: Rating = Rating(6),
    val review: String = "",
    val place: String = "",
    val descriptorIds: Set<String> = emptySet(),
)

class NotAuthorException : IllegalStateException("Solo l'autore può modificare questa bevuta")

@Singleton
class TastingRepository @Inject constructor(
    private val dao: TastingDao,
    private val clock: ChangeClock,
    private val cellars: CellarRepository,
) {
    fun observeForWine(wineId: String): Flow<List<TastingWithContext>> = dao.observeForWine(wineId)

    suspend fun get(id: String): TastingEntity? = dao.get(id)

    suspend fun canEdit(tasting: TastingEntity): Boolean = tasting.authorId == clock.selfId()

    /** Crea (id null) o modifica una bevuta. Le bevute di altri autori non sono modificabili. */
    suspend fun save(id: String?, draft: TastingDraft): String {
        val self = clock.selfId()
        val now = clock.next()
        val existing = id?.let { dao.get(it) }
        if (existing != null && existing.authorId != self) throw NotAuthorException()
        val t = TastingEntity(
            id = existing?.id ?: Ids.newId(),
            vintageId = draft.vintageId,
            authorId = self,
            date = draft.date.toEpochDay(),
            ratingHalves = draft.rating.halves,
            review = draft.review.trim(),
            place = draft.place.trim(),
            descriptorIds = draft.descriptorIds.sorted(),
            updatedAt = now,
        )
        dao.upsert(t)
        return t.id
    }

    suspend fun delete(id: String) {
        val t = dao.get(id) ?: return
        if (t.authorId != clock.selfId()) throw NotAuthorException()
        // La bottiglia eventualmente tolta per questa bevuta torna in cantina.
        cellars.setTastingBottle(t.id, t.vintageId, null, LocalDate.ofEpochDay(t.date))
        dao.upsert(t.copy(deleted = true, updatedAt = clock.next()))
    }
}
