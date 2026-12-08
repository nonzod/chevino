package app.chevino.core.data.repo

import app.chevino.core.data.db.CellarMovementEntity
import app.chevino.core.data.db.VintageEntity
import app.chevino.core.data.db.WineEntity
import app.chevino.core.data.testing.TestPhone
import app.chevino.core.data.testing.err
import app.chevino.core.data.testing.ok
import app.chevino.core.model.CellarError
import app.chevino.core.model.CellarId
import app.chevino.core.model.CellarLayout
import app.chevino.core.model.MovementReason
import app.chevino.core.model.Price
import app.chevino.core.model.RackId
import app.chevino.core.model.Slot
import app.chevino.core.model.TastingId
import app.chevino.core.model.VintageId
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
class RackTest {
    private val phone = TestPhone("u1", "Anna")
    private val repo get() = phone.cellars
    private var cellar = CellarId("")
    private val v1 = VintageId("v1")
    private val v2 = VintageId("v2")

    @Before
    fun setUp() = runTest {
        phone.db.wineDao().upsert(WineEntity("w1", "Gaja", "Barbaresco", createdBy = "u1", updatedAt = "1"))
        phone.db.wineDao().upsertVintage(VintageEntity("v1", "w1", 2016, "u1", "1"))
        phone.db.wineDao().upsertVintage(VintageEntity("v2", "w1", 2019, "u1", "1"))
        cellar = repo.createCellar("Casa", shared = false).ok()
    }

    @After fun tearDown() = phone.close()

    private suspend fun layout(): CellarLayout = repo.observeLayouts().first()[cellar] ?: CellarLayout.empty(cellar)
    private suspend fun quantity(v: VintageId) = phone.db.cellarDao().quantity(cellar.value, v.value)
    private suspend fun rack(rows: Int, cols: Int): RackId = repo.createRack(cellar, "Scaffale", rows, cols).ok()

    @Test
    fun `carico in caselle e senza posizione`() = runTest {
        val rack = rack(3, 4)
        repo.addBottles(cellar, v1, listOf(Slot(rack, 0, 0), Slot(rack, 2, 3)), unplaced = 2, price = Price(1500)).ok()

        val layout = layout()
        assertEquals(4, layout.totals[v1])
        assertEquals(2, layout.unplaced[v1])
        assertFalse(layout.isFree(Slot(rack, 0, 0)))
        assertTrue(layout.isFree(Slot(rack, 1, 1)))
        assertFalse(layout.isFree(Slot(rack, 3, 0))) // fuori dalla griglia
        assertEquals(10, layout.freeSlots(rack))
        assertEquals(4, quantity(v1))
    }

    @Test
    fun `casella occupata rifiutata senza caricare nulla`() = runTest {
        val rack = rack(2, 2)
        repo.addBottles(cellar, v1, listOf(Slot(rack, 0, 0)), unplaced = 0).ok()
        assertEquals(CellarError.SlotTaken, repo.addBottles(cellar, v2, listOf(Slot(rack, 1, 1), Slot(rack, 0, 0)), unplaced = 0).err())
        assertEquals(0, quantity(v2))
    }

    @Test
    fun `limiti di nome, dimensioni e quantità`() = runTest {
        assertEquals(CellarError.InvalidName, repo.createCellar("   ", shared = true).err())
        assertEquals(CellarError.InvalidSize, repo.createRack(cellar, "X", 0, 3).err())
        assertEquals(CellarError.InvalidSize, repo.addBottles(cellar, v1, emptyList(), unplaced = 0).err())
        assertEquals(CellarError.NotEnoughBottles, repo.removeOne(cellar, v1, MovementReason.ALTRO).err())
    }

    @Test
    fun `rimozione automatica prima le senza posizione poi la casella più recente`() = runTest {
        val rack = rack(2, 2)
        repo.addBottles(cellar, v1, listOf(Slot(rack, 0, 0)), unplaced = 1).ok()
        repo.addBottles(cellar, v1, listOf(Slot(rack, 1, 1)), unplaced = 0).ok()

        repo.removeOne(cellar, v1, MovementReason.ALTRO).ok()
        var layout = layout()
        assertEquals(0, layout.unplaced[v1] ?: 0)
        assertEquals(2, layout.occupants.size)

        repo.removeOne(cellar, v1, MovementReason.ALTRO).ok()
        layout = layout()
        assertTrue(layout.isFree(Slot(rack, 1, 1)))
        assertFalse(layout.isFree(Slot(rack, 0, 0)))
    }

    @Test
    fun `bevuta libera la casella e annullarla la rioccupa`() = runTest {
        val rack = rack(2, 2)
        repo.addBottles(cellar, v1, listOf(Slot(rack, 0, 1)), unplaced = 0).ok()
        repo.setTastingBottle(TastingId("t1"), v1, cellar, LocalDate.now()).ok()
        assertTrue(layout().isFree(Slot(rack, 0, 1)))
        repo.setTastingBottle(TastingId("t1"), v1, null, LocalDate.now()).ok()
        assertFalse(layout().isFree(Slot(rack, 0, 1)))
    }

    @Test
    fun `spostare e collocare non cambiano la giacenza`() = runTest {
        val rack = rack(2, 2)
        repo.addBottles(cellar, v1, listOf(Slot(rack, 0, 0)), unplaced = 1).ok()
        repo.moveBottle(cellar, v1, Slot(rack, 0, 0), Slot(rack, 1, 0)).ok()
        repo.placeBottle(cellar, v1, Slot(rack, 1, 1)).ok()
        val layout = layout()
        assertEquals(2, layout.totals[v1])
        assertEquals(0, layout.unplacedTotal)
        assertEquals(setOf(Slot(rack, 1, 0), Slot(rack, 1, 1)), layout.occupants.keys)
        repo.moveBottle(cellar, v1, Slot(rack, 1, 0), null).ok()
        assertEquals(1, layout().unplaced[v1])
        assertEquals(2, quantity(v1))
    }

    @Test
    fun `non si restringe sotto le bottiglie e l'eliminazione le lascia senza posizione`() = runTest {
        val rack = rack(4, 4)
        repo.addBottles(cellar, v1, listOf(Slot(rack, 2, 1)), unplaced = 0).ok()
        assertEquals(3 to 2, layout().minSize(rack))
        assertEquals(CellarError.RackTooSmall, repo.updateRack(rack, "Scaffale", 2, 4).err())
        repo.updateRack(rack, "Grande", 3, 2).ok()
        assertEquals("Grande", layout().rack(rack)?.name)

        repo.deleteRack(rack)
        val layout = layout()
        assertTrue(layout.racks.isEmpty())
        assertEquals(1, layout.unplaced[v1])
        // Si può ancora togliere: esce dalle senza posizione.
        repo.removeOne(cellar, v1, MovementReason.ALTRO).ok()
        assertEquals(0, quantity(v1))
    }

    @Test
    fun `stessa casella da due telefoni = conflitto`() = runTest {
        val rack = rack(2, 2)
        repo.addBottles(cellar, v1, listOf(Slot(rack, 0, 0)), unplaced = 0).ok()
        // Movimento arrivato da un altro telefono, che non vedeva la casella occupata.
        phone.db.cellarDao().upsertMovement(
            CellarMovementEntity(
                "x", cellar.value, "v2", 1, MovementReason.ACQUISTO, 0, "u2", updatedAt = "z",
                rackId = rack.value, slotRow = 0, slotCol = 0,
            ),
        )
        val layout = layout()
        assertTrue(layout.isConflict(Slot(rack, 0, 0)))
        assertEquals(2, layout.occupants[Slot(rack, 0, 0)]?.size)
    }

    @Test
    fun `i flussi seguono il cambio di identità`() = runTest {
        repo.createCellar("Condivisa", shared = true).ok()
        assertEquals(2, repo.observeCellars().first().size)
        // Un'altra identità (es. dopo un ripristino) non vede la cantina condivisa di cui non è membro.
        phone.identity.set(phone.identity.current()!!.copy(userId = "u9"))
        assertEquals(listOf("Casa"), repo.observeCellars().first().map { it.name })
    }
}
