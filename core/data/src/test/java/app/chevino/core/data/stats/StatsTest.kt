package app.chevino.core.data.stats

import app.chevino.core.data.db.CellarEntity
import app.chevino.core.data.db.CellarMovementEntity
import app.chevino.core.data.db.DescriptorEntity
import app.chevino.core.data.db.TastingEntity
import app.chevino.core.data.db.VintageEntity
import app.chevino.core.data.db.WineEntity
import app.chevino.core.model.DescriptorKind
import app.chevino.core.model.MovementReason
import app.chevino.core.model.WineColor
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class StatsTest {
    private val today = LocalDate.of(2026, 12, 5)
    private fun day(y: Int, m: Int) = LocalDate.of(y, m, 10).toEpochDay()

    @Test
    fun `conteggi, medie, mesi e cantina`() {
        val wines = listOf(
            WineEntity("w1", "Gaja", "Barbaresco", region = "Piemonte", color = WineColor.ROSSO, createdBy = "me", updatedAt = "1"),
            WineEntity("w2", "Jermann", "Vintage Tunina", region = "Friuli", color = WineColor.BIANCO, createdBy = "me", updatedAt = "1"),
            WineEntity("w3", "Doppione", "X", mergedInto = "w1", createdBy = "me", updatedAt = "1"),
        )
        val vintages = listOf(VintageEntity("v1", "w1", 2017, "me", "1"), VintageEntity("v2", "w2", 2020, "me", "1"))
        val odor = DescriptorEntity("d1", DescriptorKind.ODORE, "frutta", "Ciliegia", "Cherry", true, "seed", "1")
        val tastings = listOf(
            TastingEntity("t1", "v1", "me", day(2026, 12), 10, descriptorIds = listOf("d1"), updatedAt = "1"),
            TastingEntity("t2", "v1", "friend", day(2026, 1), 8, descriptorIds = listOf("d1"), updatedAt = "1"),
            TastingEntity("t3", "v2", "me", day(2025, 6), 6, updatedAt = "1"), // fuori dagli ultimi 12 mesi
            TastingEntity("t4", "v2", "me", day(2026, 12), 2, updatedAt = "1", deleted = true),
        )
        val cellars = listOf(CellarEntity("c1", "Casa", false, "me", "1"), CellarEntity("c2", "Altrui", true, "x", "1"))
        val movements = listOf(
            CellarMovementEntity("m1", "c1", "v1", 3, MovementReason.ACQUISTO, 0, "me", updatedAt = "1"),
            CellarMovementEntity("m2", "c1", "v1", -1, MovementReason.BEVUTA, 0, "me", updatedAt = "1"),
            CellarMovementEntity("m3", "c2", "v2", 6, MovementReason.ACQUISTO, 0, "x", updatedAt = "1"), // non membro
        )
        fun run(onlyMine: Boolean) = StatsRepositoryImpl.compute(
            "me", onlyMine, today, emptyList(), wines, vintages, tastings, listOf(odor), cellars, emptyList(), movements,
        )

        val all = run(false)
        assertEquals(2, all.wines)
        assertEquals(3, all.tastings)
        assertEquals(8.0, all.average!!.halves, 0.001)
        assertEquals(listOf(0, 0, 0, 0, 1, 0, 1, 0, 1), all.ratingDistribution)
        assertEquals(12, all.perMonth.size)
        assertEquals(1, all.perMonth.first().count) // gennaio 2026
        assertEquals(1, all.perMonth.last().count) // dicembre 2026
        assertEquals("w1", all.topWines.first().wine.id.value)
        assertEquals(2, all.topOdors.single().count)
        assertEquals(2, all.bottles)
        assertEquals(mapOf<WineColor?, Int>(WineColor.ROSSO to 2), all.bottlesByColor)
        assertEquals(listOf("Piemonte" to 2), all.bottlesByRegion)

        val mine = run(true)
        assertEquals(2, mine.tastings)
        assertEquals(8.0, mine.average!!.halves, 0.001)
    }
}
