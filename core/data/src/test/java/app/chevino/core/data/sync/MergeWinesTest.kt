package app.chevino.core.data.sync

import app.chevino.core.data.testing.TestPhone
import app.chevino.core.data.testing.ok
import app.chevino.core.model.Rating
import app.chevino.core.model.TastingDraft
import app.chevino.core.model.WineColor
import app.chevino.core.model.WineDraft
import app.chevino.core.model.WineId
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate

/** Unione di due vini scelta dall'utente. */
@RunWith(RobolectricTestRunner::class)
class MergeWinesTest {
    private val anna = TestPhone("aaaa")
    private val bruno = TestPhone("bbbb")

    @After fun tearDown() { anna.close(); bruno.close() }

    private suspend fun TestPhone.wine(draft: WineDraft, vararg years: Int?): WineId {
        val id = wines.saveWine(null, draft).ok()
        for (y in years) {
            val v = wines.addVintage(id, y).ok()
            tastings.save(null, TastingDraft(v, LocalDate.of(2026, 1, 1), Rating(8))).ok()
        }
        return id
    }

    private val full = WineDraft("Gaja", "Barbaresco", region = "Piemonte", notes = "Regalo di Carla")
    private val typo = WineDraft("Gaia", "Barbaresco", color = WineColor.ROSSO, grapes = "Nebbiolo", notes = "Buono")

    /** Resta la scheda scelta, qualunque dei due id sopravviva. */
    @Test
    fun `resta la scheda scelta, completata con l'altra`() = runTest {
        for (keepFirst in listOf(true, false)) {
            val a = anna.wine(full, 2016, 2017)
            val b = anna.wine(typo, 2017, null)
            val kept = anna.duplicates.merge(if (keepFirst) a else b, if (keepFirst) b else a)!!
            assertEquals(minOf(a.value, b.value), kept.value)

            val w = anna.wines.getWine(kept)!!
            assertEquals(if (keepFirst) "Gaja" else "Gaia", w.producer)
            assertEquals(listOf("Piemonte", "Nebbiolo", WineColor.ROSSO), listOf(w.region, w.grapes, w.color))
            assertEquals(setOf("Regalo di Carla", "Buono"), w.notes.split("\n\n").toSet())
            assertEquals(setOf(2016, 2017, null), anna.wines.observeVintages(kept).first().map { it.year }.toSet())
            assertEquals(4, anna.tastings.observeForWine(kept).first().size)
            assertEquals(1, anna.wines.observeSummaries().first().size)
            assertNull(anna.wines.getWine(if (kept == a) b else a))
            anna.wines.deleteWine(kept)
        }
    }

    @Test
    fun `un vino sparito o unito a se stesso non cambia nulla`() = runTest {
        val a = anna.wine(full, 2016)
        val b = anna.wine(typo, 2016)
        assertNull(anna.duplicates.merge(a, a))
        anna.wines.deleteWine(b)
        assertNull(anna.duplicates.merge(a, b))
        assertEquals("", anna.wines.getWine(a)!!.grapes)
    }

    @Test
    fun `la stessa unione fatta su due telefoni con scelte diverse converge`() = runTest {
        val a = anna.wine(full, 2016)
        val b = bruno.wine(typo, 2016)
        suspend fun sync() {
            val fromA = anna.merge.export("bbbb")
            val fromB = bruno.merge.export("aaaa")
            bruno.merge.apply(fromA); anna.merge.apply(fromB)
        }
        sync()
        val onAnna = anna.duplicates.merge(a, b)!!
        val onBruno = bruno.duplicates.merge(b, a)!!
        assertEquals(onAnna, onBruno)
        sync(); sync()
        assertEquals(anna.wines.getWine(onAnna), bruno.wines.getWine(onAnna))
        assertEquals(2, anna.tastings.observeForWine(onAnna).first().size)
        assertEquals(2, bruno.tastings.observeForWine(onAnna).first().size)
    }
}
