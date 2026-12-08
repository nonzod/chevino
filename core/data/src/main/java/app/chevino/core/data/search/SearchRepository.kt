package app.chevino.core.data.search

import app.chevino.core.common.DefaultDispatcher
import app.chevino.core.data.ChangeClock
import app.chevino.core.data.db.CellarDao
import app.chevino.core.data.db.TastingDao
import app.chevino.core.data.db.WineDao
import app.chevino.core.data.db.toDomain
import app.chevino.core.domain.SearchHit
import app.chevino.core.domain.SearchRepository
import app.chevino.core.model.Embeddings
import app.chevino.core.model.IndexedWine
import app.chevino.core.model.MatchScore
import app.chevino.core.model.WineId
import app.chevino.core.model.WineMatcher
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flowOn
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SearchRepositoryImpl @Inject constructor(
    private val wines: WineDao,
    private val tastings: TastingDao,
    private val cellars: CellarDao,
    private val clock: ChangeClock,
    @DefaultDispatcher private val compute: CoroutineDispatcher,
) : SearchRepository {
    /** Ricostruzione dell'indice (decodifica di tutte le impronte) fuori dal main; le versioni intermedie si saltano. */
    override fun observeMatcher(): Flow<WineMatcher> =
        combine(wines.observeActiveWines(), wines.observePhotoIndex()) { wineList, photos ->
            val byWine = photos.groupBy { it.wineId }
            WineMatcher(
                wineList.map { w ->
                    val ps = byWine[w.id].orEmpty()
                    IndexedWine(
                        wineId = WineId(w.id),
                        producer = w.producer,
                        name = w.name,
                        denomination = w.denomination,
                        labelText = ps.mapNotNull { it.ocrText }.joinToString(" "),
                        embeddings = ps.mapNotNull { p -> p.embedding?.takeIf { it.isNotEmpty() }?.let(Embeddings::fromBytes) },
                    )
                },
            )
        }.conflate().flowOn(compute)

    override suspend fun details(scores: List<MatchScore>, tastingsForFirst: Int): List<SearchHit> {
        if (scores.isEmpty()) return emptyList()
        val self = clock.selfId()
        val byId = wines.summariesByIds(scores.map { it.wineId.value }).associateBy { it.wine.id }
        return scores.mapIndexedNotNull { i, s ->
            val summary = byId[s.wineId.value] ?: return@mapIndexedNotNull null
            SearchHit(
                summary = summary.toDomain(),
                score = s.score,
                bottles = cellars.bottlesForWine(s.wineId.value, self),
                latestTastings = if (i == 0) tastings.latestForWine(s.wineId.value, tastingsForFirst).map { it.toDomain() } else emptyList(),
            )
        }
    }
}
