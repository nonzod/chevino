package app.chevino.core.data.repo

import app.chevino.core.data.db.LabelReviewDao
import app.chevino.core.data.db.LabelReviewEntity
import app.chevino.core.domain.LabelReviewRepository
import app.chevino.core.model.LabelReading
import app.chevino.core.model.LabelReview
import app.chevino.core.model.VintageId
import app.chevino.core.model.WineColor
import app.chevino.core.model.WineDraft
import app.chevino.core.model.WineId
import app.chevino.core.model.WineStyle
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class LabelReviewRepositoryImpl @Inject constructor(private val dao: LabelReviewDao) : LabelReviewRepository {
    override fun observe(wineId: WineId): Flow<LabelReview?> = dao.observe(wineId.value).map { it?.toDomain() }

    override suspend fun enqueue(wineId: WineId, vintageId: VintageId, original: LabelReading) =
        dao.upsert(LabelReviewEntity(wineId.value, vintageId.value, original.encode(), createdAt = System.currentTimeMillis()))

    override suspend fun claimNext(): LabelReview? = dao.claimNext()?.toDomain()

    override suspend fun complete(wineId: WineId, proposed: LabelReading) = dao.setProposed(wineId.value, proposed.encode())

    override suspend fun delete(wineId: WineId) = dao.delete(wineId.value)

    private fun LabelReviewEntity.toDomain() =
        LabelReview(WineId(wineId), VintageId(vintageId), decode(original), proposed?.let(::decode), attempts)

    @Serializable
    private data class ReadingJson(
        val producer: String = "",
        val name: String = "",
        val denomination: String = "",
        val region: String = "",
        val country: String = "",
        val color: String? = null,
        val style: String? = null,
        val grapes: String = "",
        val year: Int? = null,
    )

    private fun LabelReading.encode(): String = json.encodeToString(
        ReadingJson.serializer(),
        with(wine) { ReadingJson(producer, name, denomination, region, country, color?.name, style?.name, grapes, year) },
    )

    private fun decode(text: String): LabelReading = with(json.decodeFromString(ReadingJson.serializer(), text)) {
        LabelReading(
            WineDraft(
                producer, name, denomination, region, country,
                color = WineColor.entries.firstOrNull { it.name == color },
                style = WineStyle.entries.firstOrNull { it.name == style },
                grapes = grapes,
            ),
            year,
        )
    }

    private companion object {
        val json = Json { ignoreUnknownKeys = true }
    }
}
