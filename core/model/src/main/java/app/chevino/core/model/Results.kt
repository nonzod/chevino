package app.chevino.core.model

import java.time.YearMonth

/** Quanto è cambiato applicando dati ricevuti (sync o backup). */
data class MergeStats(
    val wines: Int = 0,
    val vintages: Int = 0,
    val tastings: Int = 0,
    val photos: Int = 0,
    val cellars: Int = 0,
    val movements: Int = 0,
    val racks: Int = 0,
    val other: Int = 0,
    /** Record scartati perché non validi (id, voto o dimensioni fuori formato). */
    val rejected: Int = 0,
) {
    val total: Int get() = wines + vintages + tastings + photos + cellars + movements + racks + other
}

/** Due vini probabilmente uguali (inseriti da due persone prima di sincronizzarsi). */
data class DuplicatePair(val keep: Wine, val drop: Wine, val similarity: Double)

data class BackupResult(val photos: Int, val bytes: Long)

data class RestoreResult(val stats: MergeStats, val photos: Int, val identityRestored: Boolean, val from: String)

data class MonthCount(val month: YearMonth, val count: Int)
data class TopWine(val wine: Wine, val average: RatingAverage, val tastings: Int)
data class DescriptorCount(val descriptor: Descriptor, val count: Int)
data class AuthorStats(val user: User?, val authorId: UserId, val tastings: Int, val average: RatingAverage)

data class Stats(
    val wines: Int,
    val tastings: Int,
    val average: RatingAverage?,
    /** Indice 0 = voto 1 (2 mezzi punti) … 8 = voto 5. */
    val ratingDistribution: List<Int>,
    val perMonth: List<MonthCount>,
    val topWines: List<TopWine>,
    val topOdors: List<DescriptorCount>,
    val topFlavors: List<DescriptorCount>,
    val byColor: Map<WineColor?, Int>,
    val authors: List<AuthorStats>,
    val bottles: Int,
    val bottlesByColor: Map<WineColor?, Int>,
    val bottlesByRegion: List<Pair<String, Int>>,
) {
    val isEmpty: Boolean get() = wines == 0 && tastings == 0 && bottles == 0
}
