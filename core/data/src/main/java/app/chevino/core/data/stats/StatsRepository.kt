package app.chevino.core.data.stats

import app.chevino.core.data.ChangeClock
import app.chevino.core.data.db.CellarEntity
import app.chevino.core.data.db.CellarMemberEntity
import app.chevino.core.data.db.CellarMovementEntity
import app.chevino.core.data.db.DescriptorEntity
import app.chevino.core.data.db.SyncDao
import app.chevino.core.data.db.TastingEntity
import app.chevino.core.data.db.UserEntity
import app.chevino.core.data.db.VintageEntity
import app.chevino.core.data.db.WineEntity
import app.chevino.core.model.DescriptorKind
import app.chevino.core.model.WineColor
import java.time.LocalDate
import java.time.YearMonth
import javax.inject.Inject
import javax.inject.Singleton

data class MonthCount(val month: YearMonth, val count: Int)
data class TopWine(val wine: WineEntity, val avgHalves: Double, val tastings: Int)
data class DescriptorCount(val descriptor: DescriptorEntity, val count: Int)
data class AuthorStats(val user: UserEntity?, val authorId: String, val tastings: Int, val avgHalves: Double)

data class Stats(
    val wines: Int,
    val tastings: Int,
    val avgHalves: Double?,
    /** Indice 0 = voto 1 (2 mezzi punti) … 8 = voto 5. */
    val ratingDistribution: List<Int>,
    val perMonth: List<MonthCount>,
    val topWines: List<TopWine>,
    val topOdors: List<DescriptorCount>,
    val topFlavors: List<DescriptorCount>,
    val byType: Map<WineColor?, Int>,
    val authors: List<AuthorStats>,
    val bottles: Int,
    val bottlesByType: Map<WineColor?, Int>,
    val bottlesByRegion: List<Pair<String, Int>>,
) {
    val isEmpty: Boolean get() = wines == 0 && tastings == 0 && bottles == 0
}

/** Statistiche calcolate in memoria: i dati di un'app personale stanno comodamente in RAM. */
@Singleton
class StatsRepository @Inject constructor(
    private val dao: SyncDao,
    private val clock: ChangeClock,
) {
    suspend fun compute(onlyMine: Boolean, today: LocalDate = LocalDate.now()): Stats {
        val self = clock.selfId()
        val descriptors = dao.allDescriptors()
        return compute(
            self = self, onlyMine = onlyMine, today = today,
            users = dao.users(), wines = dao.wines(), vintages = dao.vintages(), tastings = dao.tastings(),
            descriptors = descriptors, cellars = dao.cellars(), members = dao.members(), movements = dao.movements(),
        )
    }

    companion object {
        const val MONTHS = 12
        const val TOP = 5
        const val MIN_TASTINGS_FOR_TOP = 1

        fun compute(
            self: String,
            onlyMine: Boolean,
            today: LocalDate,
            users: List<UserEntity>,
            wines: List<WineEntity>,
            vintages: List<VintageEntity>,
            tastings: List<TastingEntity>,
            descriptors: List<DescriptorEntity>,
            cellars: List<CellarEntity>,
            members: List<CellarMemberEntity>,
            movements: List<CellarMovementEntity>,
        ): Stats {
            val activeWines = wines.filter { !it.deleted && it.mergedInto == null }.associateBy { it.id }
            val vintageWine = vintages.filter { !it.deleted }.associate { it.id to it.wineId }
            val all = tastings.filter { !it.deleted && vintageWine[it.vintageId] in activeWines }
            val ts = if (onlyMine) all.filter { it.authorId == self } else all
            val wineOf = { t: TastingEntity -> activeWines.getValue(vintageWine.getValue(t.vintageId)) }

            val distribution = MutableList(9) { 0 }
            ts.forEach { distribution[(it.ratingHalves - 2).coerceIn(0, 8)]++ }

            val first = YearMonth.from(today).minusMonths(MONTHS - 1L)
            val perMonth = (0 until MONTHS).map { i ->
                val m = first.plusMonths(i.toLong())
                MonthCount(m, ts.count { YearMonth.from(LocalDate.ofEpochDay(it.date)) == m })
            }

            val topWines = ts.groupBy { wineOf(it).id }
                .filterValues { it.size >= MIN_TASTINGS_FOR_TOP }
                .map { (id, list) -> TopWine(activeWines.getValue(id), list.map { it.ratingHalves }.average(), list.size) }
                .sortedWith(compareByDescending<TopWine> { it.avgHalves }.thenByDescending { it.tastings })
                .take(TOP)

            val descById = descriptors.filter { !it.deleted }.associateBy { it.id }
            val descCounts = ts.flatMap { it.descriptorIds }.groupingBy { it }.eachCount()
                .mapNotNull { (id, n) -> descById[id]?.let { DescriptorCount(it, n) } }
                .sortedByDescending { it.count }
            val usersById = users.associateBy { it.id }
            val authors = all.groupBy { it.authorId }
                .map { (id, list) -> AuthorStats(usersById[id], id, list.size, list.map { it.ratingHalves }.average()) }
                .sortedByDescending { it.tastings }

            // Cantina: solo quelle visibili (personali o condivise di cui si è membri).
            val visible = cellars.filter { c ->
                !c.deleted && (!c.shared || members.any { it.cellarId == c.id && it.userId == self && !it.deleted })
            }.map { it.id }.toSet()
            val stock = movements.filter { !it.deleted && it.cellarId in visible }
                .groupBy { it.vintageId }.mapValues { (_, m) -> m.sumOf { it.delta } }
                .filterValues { it > 0 }
                .mapNotNull { (vid, n) -> vintageWine[vid]?.let { activeWines[it] }?.let { it to n } }

            return Stats(
                wines = activeWines.size,
                tastings = ts.size,
                avgHalves = ts.takeIf { it.isNotEmpty() }?.map { it.ratingHalves }?.average(),
                ratingDistribution = distribution,
                perMonth = perMonth,
                topWines = topWines,
                topOdors = descCounts.filter { it.descriptor.kind == DescriptorKind.ODORE }.take(TOP * 2),
                topFlavors = descCounts.filter { it.descriptor.kind == DescriptorKind.SAPORE }.take(TOP * 2),
                byType = ts.groupingBy { wineOf(it).color }.eachCount(),
                authors = authors,
                bottles = stock.sumOf { it.second },
                bottlesByType = stock.groupBy { it.first.color }.mapValues { (_, l) -> l.sumOf { it.second } },
                bottlesByRegion = stock.groupBy { it.first.region.ifBlank { it.first.country } }
                    .mapValues { (_, l) -> l.sumOf { it.second } }.toList().sortedByDescending { it.second }.take(TOP * 2),
            )
        }
    }
}
