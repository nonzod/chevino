package app.chevino.core.domain.usecase

import app.chevino.core.domain.FakeCellars
import app.chevino.core.domain.FakeStore
import app.chevino.core.domain.FakeTastings
import app.chevino.core.domain.FakeWines
import app.chevino.core.model.CellarError
import app.chevino.core.model.CellarId
import app.chevino.core.model.Outcome
import app.chevino.core.model.TastingDraft
import app.chevino.core.model.TastingId
import app.chevino.core.model.VintageId
import app.chevino.core.model.WineDraft
import app.chevino.core.model.WineError
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class UseCaseTest {
    private val store = FakeStore()
    private val tastings = FakeTastings(store)
    private val cellars = FakeCellars(store)
    private val saveTasting = SaveTasting(tastings, cellars, store.tx)
    private val deleteTasting = DeleteTasting(tastings, cellars, store.tx)

    private val casa = CellarId("casa")
    private val v1 = VintageId("v1")
    private val draft = TastingDraft(v1, LocalDate.of(2026, 12, 1))

    @Test
    fun `bevuta con bottiglia toglie una bottiglia`() = runTest {
        store.stock = mapOf((casa to v1) to 2)
        val id = (saveTasting(null, draft, casa, newId = TastingId("nuova")) as Outcome.Success).value
        assertEquals(TastingId("nuova"), id)
        assertEquals(1, store.stock[casa to v1])
        assertEquals(casa, store.takenBy[id]?.cellarId)
    }

    @Test
    fun `bottiglie finite - non si salva nulla`() = runTest {
        val result = saveTasting(null, draft, casa, newId = TastingId("nuova"))
        assertEquals(Outcome.Failure(CellarError.NotEnoughBottles), result)
        assertTrue(store.tastings.isEmpty())
    }

    @Test
    fun `ripetere il salvataggio con lo stesso id non duplica`() = runTest {
        val id = TastingId("nuova")
        assertTrue(saveTasting(null, draft, casa, newId = id) is Outcome.Failure)
        // L'utente riprova senza bottiglia, e poi salva ancora (doppio tocco).
        saveTasting(null, draft, null, newId = id)
        saveTasting(null, draft.copy(review = "buono"), null, newId = id)
        assertEquals(1, store.tastings.size)
        assertEquals("buono", store.tastings.getValue(id).review)
    }

    @Test
    fun `eliminare una bevuta rimette la bottiglia`() = runTest {
        store.stock = mapOf((casa to v1) to 1)
        val id = (saveTasting(null, draft, casa) as Outcome.Success).value
        assertEquals(0, store.stock[casa to v1])
        assertEquals(Outcome.success(), deleteTasting(id))
        assertEquals(1, store.stock[casa to v1])
        assertNull(store.tastings[id])
    }

    @Test
    fun `scelta della cantina`() {
        val a = CellarId("a")
        val b = CellarId("b")
        assertNull(chooseBottleCellar(false, a, listOf(a, b)))
        assertEquals(b, chooseBottleCellar(true, b, listOf(a, b)))
        assertEquals(a, chooseBottleCellar(true, CellarId("sparita"), listOf(a, b)))
        assertNull(chooseBottleCellar(true, a, emptyList()))
    }

    @Test
    fun `vino nuovo con anno non valido non lascia un vino senza annata`() = runTest {
        val save = SaveWine(FakeWines(store), store.tx)
        val result = save(null, WineDraft(producer = "Gaja"), firstYear = 3000)
        assertEquals(Outcome.Failure(WineError.InvalidYear(3000)), result)
        assertTrue(store.wines.isEmpty())
        assertTrue(save(null, WineDraft(producer = "Gaja"), firstYear = 2016) is Outcome.Success)
        assertEquals(1, store.vintages.size)
    }
}
