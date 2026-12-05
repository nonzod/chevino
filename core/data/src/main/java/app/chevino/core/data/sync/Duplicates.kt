package app.chevino.core.data.sync

import androidx.room.withTransaction
import app.chevino.core.data.ChangeClock
import app.chevino.core.data.db.ChevinoDatabase
import app.chevino.core.data.db.SyncDao
import app.chevino.core.data.db.WineEntity
import java.text.Normalizer
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.max
import kotlin.math.min

data class DuplicatePair(val keep: WineEntity, val drop: WineEntity, val similarity: Double)

/**
 * Trova e unisce vini doppi (lo stesso vino inserito da due persone prima di sincronizzarsi).
 * Il vino che resta è sempre quello con l'id minore: così due telefoni che uniscono la stessa
 * coppia arrivano allo stesso risultato senza accordarsi.
 */
@Singleton
class Duplicates @Inject constructor(
    private val db: ChevinoDatabase,
    private val dao: SyncDao,
    private val clock: ChangeClock,
) {
    suspend fun find(): List<DuplicatePair> {
        val wines = dao.wines().filter { !it.deleted && it.mergedInto == null }
        return findIn(wines)
    }

    /** Unisce [drop] in [keep]: annate, foto, bevute e bottiglie passano a [keep]. */
    suspend fun merge(pair: DuplicatePair) {
        val (keep, drop) = ordered(pair.keep, pair.drop)
        db.withTransaction {
            val vintages = dao.vintages().filter { !it.deleted }
            val keepByYear = vintages.filter { it.wineId == keep.id }.associateBy { it.year }
            val dropVintages = vintages.filter { it.wineId == drop.id }
            val tastings = dao.tastings()
            val photos = dao.photos()
            val movements = dao.movements()

            for (v in dropVintages) {
                val target = keepByYear[v.year]
                if (target == null) {
                    dao.upsertVintages(listOf(v.copy(wineId = keep.id, updatedAt = clock.next())))
                } else {
                    // Stessa annata in entrambi: tutto passa all'annata del vino che resta.
                    dao.upsertTastings(tastings.filter { it.vintageId == v.id }.map { it.copy(vintageId = target.id, updatedAt = clock.next()) })
                    dao.upsertMovements(movements.filter { it.vintageId == v.id }.map { it.copy(vintageId = target.id, updatedAt = clock.next()) })
                    dao.upsertPhotos(photos.filter { it.vintageId == v.id }.map { it.copy(vintageId = target.id, updatedAt = clock.next()) })
                    dao.upsertVintages(listOf(v.copy(deleted = true, updatedAt = clock.next())))
                }
            }
            dao.upsertPhotos(
                dao.photos().filter { it.wineId == drop.id }.map { it.copy(wineId = keep.id, updatedAt = clock.next()) },
            )
            dao.upsertWines(listOf(drop.copy(mergedInto = keep.id, updatedAt = clock.next())))
        }
    }

    companion object {
        const val THRESHOLD = 0.92

        fun ordered(a: WineEntity, b: WineEntity) = if (a.id <= b.id) a to b else b to a

        fun findIn(wines: List<WineEntity>): List<DuplicatePair> {
            val keyed = wines.map { it to key(it) }.filter { it.second.isNotBlank() }
            val out = mutableListOf<DuplicatePair>()
            for (i in keyed.indices) for (j in i + 1 until keyed.size) {
                val (a, ka) = keyed[i]
                val (b, kb) = keyed[j]
                if (a.denomination.isNotBlank() && b.denomination.isNotBlank() && norm(a.denomination) != norm(b.denomination)) continue
                val sim = jaroWinkler(ka, kb)
                if (sim >= THRESHOLD) {
                    val (keep, drop) = ordered(a, b)
                    out += DuplicatePair(keep, drop, sim)
                }
            }
            return out.sortedByDescending { it.similarity }
        }

        private fun key(w: WineEntity) = norm("${w.producer} ${w.name}")

        fun norm(s: String): String =
            Normalizer.normalize(s, Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "")
                .lowercase().replace(Regex("[^a-z0-9]+"), " ").trim()

        fun jaroWinkler(a: String, b: String): Double {
            if (a == b) return 1.0
            if (a.isEmpty() || b.isEmpty()) return 0.0
            val range = max(0, max(a.length, b.length) / 2 - 1)
            val aMatch = BooleanArray(a.length)
            val bMatch = BooleanArray(b.length)
            var matches = 0
            for (i in a.indices) {
                for (j in max(0, i - range) until min(b.length, i + range + 1)) {
                    if (bMatch[j] || a[i] != b[j]) continue
                    aMatch[i] = true; bMatch[j] = true; matches++; break
                }
            }
            if (matches == 0) return 0.0
            var t = 0
            var k = 0
            for (i in a.indices) {
                if (!aMatch[i]) continue
                while (!bMatch[k]) k++
                if (a[i] != b[k]) t++
                k++
            }
            val m = matches.toDouble()
            val jaro = (m / a.length + m / b.length + (m - t / 2.0) / m) / 3.0
            var prefix = 0
            while (prefix < min(4, min(a.length, b.length)) && a[prefix] == b[prefix]) prefix++
            return jaro + prefix * 0.1 * (1 - jaro)
        }
    }
}
