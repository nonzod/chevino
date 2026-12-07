package app.chevino.core.data.db

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.chevino.core.model.PhotoKind
import app.chevino.core.model.WineColor
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class WineDaoTest {
    private lateinit var db: ChevinoDatabase
    private lateinit var wines: WineDao
    private lateinit var tastings: TastingDao

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), ChevinoDatabase::class.java)
            .allowMainThreadQueries().build()
        wines = db.wineDao()
        tastings = db.tastingDao()
    }

    @After fun tearDown() = db.close()

    private fun wine(id: String, producer: String, name: String, denomination: String = "", deleted: Boolean = false) =
        WineEntity(id, producer, name, denomination, color = WineColor.ROSSO, createdBy = "u1", updatedAt = "1", deleted = deleted)

    private fun tasting(id: String, vintageId: String, halves: Int, day: Long, deleted: Boolean = false) =
        TastingEntity(id, vintageId, "u1", day, halves, descriptorIds = listOf("o.x"), updatedAt = "1", deleted = deleted)

    @Test
    fun `riepilogo con media, conteggio e copertina`() = runTest {
        wines.upsert(wine("w1", "Bartolo Mascarello", "Barolo", "Barolo DOCG"))
        wines.upsertVintage(VintageEntity("v1", "w1", 2016, "u1", "1"))
        wines.upsertVintage(VintageEntity("v2", "w1", 2017, "u1", "1"))
        tastings.upsert(tasting("t1", "v1", 9, 100))
        tastings.upsert(tasting("t2", "v2", 8, 200))
        tastings.upsert(tasting("t3", "v2", 2, 300, deleted = true))
        wines.upsertPhoto(PhotoEntity("p1", "w1", "v1", PhotoKind.BOTTIGLIA, "bottle", 1, 1, createdBy = "u1", updatedAt = "1"))
        wines.upsertPhoto(PhotoEntity("p2", "w1", "v1", PhotoKind.ETICHETTA, "label", 1, 1, createdBy = "u1", updatedAt = "0"))

        val s = wines.observeSummaries().first().single()
        assertEquals(2, s.tastingCount)
        assertEquals(8.5, s.avgHalves!!, 0.001)
        assertEquals(200L, s.lastTastedDay)
        assertEquals("label", s.coverSha)
        assertEquals(listOf("o.x"), tastings.get("t1")!!.descriptorIds)
    }

    @Test
    fun `vini cancellati o uniti esclusi dalla lista`() = runTest {
        wines.upsert(wine("w1", "A", "Uno"))
        wines.upsert(wine("w2", "B", "Due", deleted = true))
        wines.upsert(wine("w3", "C", "Tre").copy(mergedInto = "w1"))
        assertEquals(listOf("w1"), wines.observeSummaries().first().map { it.wine.id })
    }

    @Test
    fun `ricerca full text per prefisso e senza accenti`() = runTest {
        wines.upsert(wine("w1", "Château Margaux", "Pavillon Rouge", "Margaux AOC"))
        wines.upsert(wine("w2", "Gaja", "Barbaresco", "Barbaresco DOCG"))

        assertEquals(listOf("w1"), wines.observeSearch(FtsQuery.from("chateau marg")!!).first().map { it.wine.id })
        assertEquals(listOf("w2"), wines.observeSearch(FtsQuery.from("barba")!!).first().map { it.wine.id })

        // L'indice FTS segue gli aggiornamenti della tabella
        wines.upsert(wine("w2", "Gaja", "Sorì Tildìn", "Langhe DOC"))
        assertEquals(emptyList<String>(), wines.observeSearch(FtsQuery.from("barbaresco")!!).first().map { it.wine.id })
        assertEquals(listOf("w2"), wines.observeSearch(FtsQuery.from("tildin")!!).first().map { it.wine.id })
    }

    @Test
    fun `query con soli simboli non produce espressione`() {
        assertNull(FtsQuery.from("  \"*()  "))
        assertEquals("barolo* 2016*", FtsQuery.from("Barolo, 2016!"))
    }

    @Test
    fun `annate ordinate con NV in fondo e ricerca per anno nullo`() = runTest {
        wines.upsert(wine("w1", "A", "Uno"))
        wines.upsertVintage(VintageEntity("nv", "w1", null, "u1", "1"))
        wines.upsertVintage(VintageEntity("v15", "w1", 2015, "u1", "1"))
        wines.upsertVintage(VintageEntity("v19", "w1", 2019, "u1", "1"))
        assertEquals(listOf("v19", "v15", "nv"), wines.observeVintages("w1").first().map { it.id })
        assertEquals("nv", wines.findVintage("w1", null)?.id)
        assertEquals("v15", wines.findVintage("w1", 2015)?.id)
    }

    @Test
    fun `ricerca OR per vini simili`() = runTest {
        wines.upsert(wine("w1", "Bartolo Mascarello", "Barolo", "Barolo DOCG"))
        wines.upsert(wine("w2", "Gaja", "Barbaresco", "Barbaresco DOCG"))
        val match = FtsQuery.anyOf("Az Agr Bartolo Mascarello 2016 Barolo")!!
        assertEquals(listOf("w1"), wines.searchOnce(match).map { it.id })
        assertNull(FtsQuery.anyOf("ab 12"))
    }
}
