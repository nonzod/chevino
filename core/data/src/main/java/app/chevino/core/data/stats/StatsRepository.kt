package app.chevino.core.data.stats

import androidx.room.withTransaction
import app.chevino.core.common.DefaultDispatcher
import app.chevino.core.data.ChangeClock
import app.chevino.core.data.db.ChevinoDatabase
import app.chevino.core.data.db.toDomain
import app.chevino.core.domain.StatsRepository
import app.chevino.core.model.AuthorStats
import app.chevino.core.model.DescriptorCount
import app.chevino.core.model.MonthCount
import app.chevino.core.model.RatingAverage
import app.chevino.core.model.Stats
import app.chevino.core.model.TopWine
import app.chevino.core.model.UserId
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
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
import java.time.LocalDate
import java.time.YearMonth
import javax.inject.Inject
import javax.inject.Singleton

/** Statistiche calcolate in memoria: i dati di un'app personale stanno comodamente in RAM. */
@Singleton
class StatsRepositoryImpl @Inject constructor(
    private val db: ChevinoDatabase,
    private val dao: SyncDao,
    private val clock: ChangeClock,
    @DefaultDispatcher private val compute: CoroutineDispatcher,
) : StatsRepository {
    override suspend fun compute(onlyMine: Boolean, today: LocalDate): Stats {
        val self = clock.selfId()
        // Lettura in transazione: un'istantanea coerente anche se nel frattempo arriva un sync.
        val snapshot = db.withTransaction {
            Snapshot(
                dao.users(), dao.wines(), dao.vintages(), dao.tastings(), dao.allDescriptors(),
                dao.cellars(), dao.members(), dao.movements(),
            )
        }
        return withContext(compute) {
            with(snapshot) {
                compute(self, onlyMine, today, users, wines, vintages, tastings, descriptors, cellars, members, movements)
            }
        }
    }

    private class Snapshot(
        val users: List<UserEntity>,
        val wines: List<WineEntity>,
        val vintages: List<VintageEntity>,
        val tastings: List<TastingEntity>,
        val descriptors: List<DescriptorEntity>,
        val cellars: List<CellarEntity>,
        val members: List<CellarMemberEntity>,
        val movements: List<CellarMovementEntity>,
    )

    companion object {
        const val MONTHS = 12
        const val TOP = 5
        const val MIN_TASTINGS_FOR_TOP = 1

        private fun average(list: List<TastingEntity>) = RatingAverage(list.map { it.ratingHalves }.average())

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
                .map { (id, list) -> TopWine(activeWines.getValue(id).toDomain(), average(list), list.size) }
                .sortedWith(compareByDescending<TopWine> { it.average.halves }.thenByDescending { it.tastings })
                .take(TOP)

            val descById = descriptors.filter { !it.deleted }.associateBy { it.id }
            val descCounts = ts.flatMap { it.descriptorIds }.groupingBy { it }.eachCount()
                .mapNotNull { (id, n) -> descById[id]?.let { DescriptorCount(it.toDomain(), n) } }
                .sortedByDescending { it.count }
            val usersById = users.associateBy { it.id }
            val authors = all.groupBy { it.authorId }
                .map { (id, list) -> AuthorStats(usersById[id]?.toDomain(), UserId(id), list.size, average(list)) }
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
                average = ts.takeIf { it.isNotEmpty() }?.let(::average),
                ratingDistribution = distribution,
                perMonth = perMonth,
                topWines = topWines,
                topOdors = descCounts.filter { it.descriptor.kind == DescriptorKind.ODORE }.take(TOP * 2),
                topFlavors = descCounts.filter { it.descriptor.kind == DescriptorKind.SAPORE }.take(TOP * 2),
                byColor = ts.groupingBy { wineOf(it).color }.eachCount(),
                authors = authors,
                bottles = stock.sumOf { it.second },
                bottlesByColor = stock.groupBy { it.first.color }.mapValues { (_, l) -> l.sumOf { it.second } },
                bottlesByRegion = stock.groupBy { it.first.region.ifBlank { it.first.country } }
                    .mapValues { (_, l) -> l.sumOf { it.second } }.toList().sortedByDescending { it.second }.take(TOP * 2),
            )
        }
    }
}
