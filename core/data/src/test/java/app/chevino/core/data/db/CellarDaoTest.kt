package app.chevino.core.data.db

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.chevino.core.model.MovementReason
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class CellarDaoTest {
    private lateinit var db: ChevinoDatabase
    private lateinit var cellars: CellarDao
    private var n = 0

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), ChevinoDatabase::class.java)
            .allowMainThreadQueries().build()
        cellars = db.cellarDao()
    }

    @After fun tearDown() = db.close()

    private suspend fun move(cellar: String, vintage: String, delta: Int, deleted: Boolean = false, tasting: String? = null) =
        cellars.upsertMovement(
            CellarMovementEntity(
                "m${n++}", cellar, vintage, delta, if (delta > 0) MovementReason.ACQUISTO else MovementReason.BEVUTA,
                0, "u1", tastingId = tasting, updatedAt = "1", deleted = deleted,
            ),
        )

    private suspend fun seed() {
        db.wineDao().upsert(WineEntity("w1", "Gaja", "Barbaresco", createdBy = "u1", updatedAt = "1"))
        db.wineDao().upsertVintage(VintageEntity("v1", "w1", 2016, "u1", "1"))
        db.wineDao().upsertVintage(VintageEntity("v2", "w1", 2019, "u1", "1"))
        cellars.upsert(CellarEntity("c1", "Casa", false, "u1", "1"))
        cellars.upsert(CellarEntity("c2", "Condivisa", true, "u1", "1"))
        cellars.upsertMember(CellarMemberEntity("c2:u1", "c2", "u1", "1"))
    }

    @Test
    fun `giacenza = somma dei movimenti non cancellati`() = runTest {
        seed()
        move("c1", "v1", 6)
        move("c1", "v1", -1)
        move("c1", "v1", -1, deleted = true)
        move("c2", "v1", 2)
        move("c1", "v2", 1)
        move("c1", "v2", -1) // finita: non compare in lista

        val stock = cellars.observeStock("u1").first()
        assertEquals(listOf("c1:v1:5", "c2:v1:2"), stock.map { "${it.cellarId}:${it.vintageId}:${it.quantity}" }.sorted())
        assertEquals("Barbaresco", stock.first().wine.name)
        assertEquals(2016, stock.first().year)
        assertEquals(5, cellars.quantity("c1", "v1"))
        assertEquals(0, cellars.quantity("c1", "v2"))
        assertEquals(0, cellars.quantity("c2", "v2"))
    }

    @Test
    fun `cantina cancellata esclusa dalla giacenza`() = runTest {
        seed()
        move("c2", "v1", 3)
        cellars.upsert(CellarEntity("c2", "Condivisa", true, "u1", "2", deleted = true))
        assertEquals(emptyList<StockRow>(), cellars.observeStock("u1").first())
        assertEquals(listOf("c1"), cellars.cellars("u1").map { it.id })
    }

    @Test
    fun `giacenza per annata e cantina del vino`() = runTest {
        seed()
        move("c1", "v1", 3)
        move("c2", "v1", 1)
        move("c1", "v2", 2)
        val rows = cellars.observeStockForWine("w1", "u1").first().map { "${it.vintageId}:${it.cellarId}:${it.quantity}" }.sorted()
        assertEquals(listOf("v1:c1:3", "v1:c2:1", "v2:c1:2"), rows)
    }

    @Test
    fun `cantina condivisa nascosta a chi non è più membro`() = runTest {
        seed()
        move("c2", "v1", 2)
        cellars.upsertMember(CellarMemberEntity("c2:u1", "c2", "u1", "2", deleted = true))
        assertEquals(listOf("c1"), cellars.cellars("u1").map { it.id })
        assertEquals(0, cellars.bottlesForWine("w1", "u1"))
    }

    @Test
    fun `movimento legato alla bevuta`() = runTest {
        seed()
        move("c1", "v1", 2)
        move("c1", "v1", -1, tasting = "t1")
        assertEquals("c1", cellars.movementForTasting("t1")?.cellarId)
    }
}
