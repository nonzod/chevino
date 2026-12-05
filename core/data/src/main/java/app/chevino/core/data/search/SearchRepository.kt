package app.chevino.core.data.search

import app.chevino.core.data.ChangeClock
import app.chevino.core.data.db.CellarDao
import app.chevino.core.data.db.TastingDao
import app.chevino.core.data.db.TastingWithContext
import app.chevino.core.data.db.WineDao
import app.chevino.core.data.db.WineSummary
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import javax.inject.Inject
import javax.inject.Singleton

data class SearchHit(
    val summary: WineSummary,
    val score: Float,
    val bottles: Int,
    val latestTastings: List<TastingWithContext>,
)

@Singleton
class SearchRepository @Inject constructor(
    private val wines: WineDao,
    private val tastings: TastingDao,
    private val cellars: CellarDao,
    private val clock: ChangeClock,
) {
    /** Indice in memoria, ricostruito quando cambiano vini o foto. */
    fun observeMatcher(): Flow<WineMatcher> =
        combine(wines.observeActiveWines(), wines.observePhotoIndex()) { wineList, photos ->
            val byWine = photos.groupBy { it.wineId }
            WineMatcher(
                wineList.map { w ->
                    val ps = byWine[w.id].orEmpty()
                    IndexedWine(
                        wineId = w.id,
                        producer = w.producer,
                        name = w.name,
                        denomination = w.denomination,
                        labelText = ps.mapNotNull { it.ocrText }.joinToString(" "),
                        embeddings = ps.mapNotNull { p -> p.embedding?.takeIf { it.isNotEmpty() }?.let(Embeddings::fromBytes) },
                    )
                },
            )
        }

    /** Dati da mostrare per i vini trovati, nell'ordine dei punteggi. */
    suspend fun details(scores: List<MatchScore>, tastingsForFirst: Int = 3): List<SearchHit> {
        if (scores.isEmpty()) return emptyList()
        val byId = wines.summariesByIds(scores.map { it.wineId }).associateBy { it.wine.id }
        return scores.mapIndexedNotNull { i, s ->
            val summary = byId[s.wineId] ?: return@mapIndexedNotNull null
            SearchHit(
                summary = summary,
                score = s.score,
                bottles = cellars.bottlesForWine(s.wineId, clock.selfId()),
                latestTastings = if (i == 0) tastings.latestForWine(s.wineId, tastingsForFirst) else emptyList(),
            )
        }
    }
}
