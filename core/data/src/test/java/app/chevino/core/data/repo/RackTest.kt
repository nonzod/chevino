package app.chevino.core.data.repo

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.chevino.core.data.ChangeClock
import app.chevino.core.data.db.CellarMovementEntity
import app.chevino.core.data.db.ChevinoDatabase
import app.chevino.core.data.db.VintageEntity
import app.chevino.core.data.db.WineEntity
import app.chevino.core.model.Identity
import app.chevino.core.model.MovementReason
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
    private lateinit var db: ChevinoDatabase
    private lateinit var repo: CellarRepository
    private lateinit var cellar: String

    @Before
    fun setUp() = runTest {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), ChevinoDatabase::class.java)
            .allowMainThreadQueries().build()
        repo = CellarRepository(db, db.cellarDao(), ChangeClock { Identity("u1", "d1", "Anna") })
        db.wineDao().upsert(WineEntity("w1", "Gaja", "Barbaresco", createdBy = "u1", updatedAt = "1"))
        db.wineDao().upsertVintage(VintageEntity("v1", "w1", 2016, "u1", "1"))
        db.wineDao().upsertVintage(VintageEntity("v2", "w1", 2019, "u1", "1"))
        cellar = repo.createCellar("Casa", shared = false)
    }

    @After fun tearDown() = db.close()

    @Test
    fun `carico in caselle e senza posizione`() = runTest {
        val rack = repo.createRack(cellar, "Scaffale", 3, 4)
        repo.addBottles(cellar, "v1", listOf(Slot(rack, 0, 0), Slot(rack, 2, 3)), unplaced = 2, unitPriceCents = 1500)

        val layout = repo.layout(cellar)
        assertEquals(4, layout.totals["v1"])
        assertEquals(2, layout.unplaced["v1"])
        assertFalse(layout.isFree(Slot(rack, 0, 0)))
        assertTrue(layout.isFree(Slot(rack, 1, 1)))
        assertFalse(layout.isFree(Slot(rack, 3, 0))) // fuori dalla griglia
        assertEquals(10, layout.freeSlots(rack))
        assertEquals(4, db.cellarDao().quantity(cellar, "v1"))
        assertEquals(4, repo.observeLayouts().first()[cellar]?.totals?.get("v1"))
    }

    @Test(expected = SlotTakenException::class)
    fun `casella occupata rifiutata`() = runTest {
        val rack = repo.createRack(cellar, "Scaffale", 2, 2)
        repo.addBottles(cellar, "v1", listOf(Slot(rack, 0, 0)), unplaced = 0)
        repo.addBottles(cellar, "v2", listOf(Slot(rack, 1, 1), Slot(rack, 0, 0)), unplaced = 0)
    }

    @Test
    fun `rimozione automatica prima le senza posizione poi la casella più recente`() = runTest {
        val rack = repo.createRack(cellar, "Scaffale", 2, 2)
        repo.addBottles(cellar, "v1", listOf(Slot(rack, 0, 0)), unplaced = 1)
        repo.addBottles(cellar, "v1", listOf(Slot(rack, 1, 1)), unplaced = 0)

        repo.removeOne(cellar, "v1", MovementReason.ALTRO)
        var layout = repo.layout(cellar)
        assertEquals(0, layout.unplaced["v1"] ?: 0)
        assertEquals(2, layout.occupants.size)

        repo.removeOne(cellar, "v1", MovementReason.ALTRO)
        layout = repo.layout(cellar)
        assertTrue(layout.isFree(Slot(rack, 1, 1)))
        assertFalse(layout.isFree(Slot(rack, 0, 0)))
    }

    @Test
    fun `bevuta libera la casella e annullarla la rioccupa`() = runTest {
        val rack = repo.createRack(cellar, "Scaffale", 2, 2)
        repo.addBottles(cellar, "v1", listOf(Slot(rack, 0, 1)), unplaced = 0)
        repo.setTastingBottle("t1", "v1", cellar, LocalDate.now())
        assertTrue(repo.layout(cellar).isFree(Slot(rack, 0, 1)))
        repo.setTastingBottle("t1", "v1", null, LocalDate.now())
        assertFalse(repo.layout(cellar).isFree(Slot(rack, 0, 1)))
    }

    @Test
    fun `spostare e collocare non cambiano la giacenza`() = runTest {
        val rack = repo.createRack(cellar, "Scaffale", 2, 2)
        repo.addBottles(cellar, "v1", listOf(Slot(rack, 0, 0)), unplaced = 1)
        repo.moveBottle(cellar, "v1", Slot(rack, 0, 0), Slot(rack, 1, 0))
        repo.placeBottle(cellar, "v1", Slot(rack, 1, 1))
        val layout = repo.layout(cellar)
        assertEquals(2, layout.totals["v1"])
        assertEquals(0, layout.unplacedTotal)
        assertEquals(setOf(Slot(rack, 1, 0), Slot(rack, 1, 1)), layout.occupants.keys)
        repo.moveBottle(cellar, "v1", Slot(rack, 1, 0), null)
        assertEquals(1, repo.layout(cellar).unplaced["v1"])
        assertEquals(2, db.cellarDao().quantity(cellar, "v1"))
    }

    @Test
    fun `non si restringe sotto le bottiglie e l'eliminazione le lascia senza posizione`() = runTest {
        val rack = repo.createRack(cellar, "Scaffale", 4, 4)
        repo.addBottles(cellar, "v1", listOf(Slot(rack, 2, 1)), unplaced = 0)
        assertEquals(3 to 2, repo.layout(cellar).minSize(rack))
        try {
            repo.updateRack(rack, "Scaffale", 2, 4)
            throw AssertionError("doveva rifiutare")
        } catch (_: RackTooSmallException) {
        }
        repo.updateRack(rack, "Grande", 3, 2)
        assertEquals("Grande", repo.layout(cellar).rack(rack)?.name)

        repo.deleteRack(rack)
        val layout = repo.layout(cellar)
        assertTrue(layout.racks.isEmpty())
        assertEquals(1, layout.unplaced["v1"])
        // Si può ancora togliere: esce dalle senza posizione.
        repo.removeOne(cellar, "v1", MovementReason.ALTRO)
        assertEquals(0, db.cellarDao().quantity(cellar, "v1"))
    }

    @Test
    fun `stessa casella da due telefoni = conflitto`() = runTest {
        val rack = repo.createRack(cellar, "Scaffale", 2, 2)
        repo.addBottles(cellar, "v1", listOf(Slot(rack, 0, 0)), unplaced = 0)
        // Movimento arrivato da un altro telefono, che non vedeva la casella occupata.
        db.cellarDao().upsertMovement(
            CellarMovementEntity(
                "x", cellar, "v2", 1, MovementReason.ACQUISTO, 0, "u2", updatedAt = "z",
                rackId = rack, slotRow = 0, slotCol = 0,
            ),
        )
        val layout = repo.layout(cellar)
        assertTrue(layout.isConflict(Slot(rack, 0, 0)))
        assertEquals(2, layout.occupants[Slot(rack, 0, 0)]?.size)
    }
}
