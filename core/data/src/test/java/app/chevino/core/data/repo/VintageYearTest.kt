package app.chevino.core.data.repo

import app.chevino.core.data.db.VintageEntity
import app.chevino.core.data.db.WineEntity
import app.chevino.core.data.testing.TestPhone
import app.chevino.core.data.testing.err
import app.chevino.core.data.testing.ok
import app.chevino.core.model.VintageId
import app.chevino.core.model.WineError
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class VintageYearTest {
    private val phone = TestPhone("u1", "Anna")
    private val dao get() = phone.db.wineDao()

    @Before
    fun setUp() = runTest {
        dao.upsert(WineEntity("w1", "Gaja", "Barbaresco", createdBy = "u1", updatedAt = "1"))
        dao.upsertVintage(VintageEntity("v1", "w1", 2016, "u1", "1"))
        dao.upsertVintage(VintageEntity("v2", "w1", 2019, "u1", "1"))
    }

    @After fun tearDown() = phone.close()

    @Test
    fun `cambiare l'anno aggiorna l'annata e la marca per la sync`() = runTest {
        phone.wines.setVintageYear(VintageId("v1"), 2017).ok()
        val v = dao.getVintage("v1")!!
        assertEquals(2017, v.year)
        assertNotEquals("1", v.updatedAt)
        // Anche "senza annata" è un valore valido.
        phone.wines.setVintageYear(VintageId("v1"), null).ok()
        assertEquals(null, dao.getVintage("v1")!!.year)
    }

    @Test
    fun `anno già usato da un'altra annata o non valido`() = runTest {
        assertEquals(WineError.VintageExists(2019), phone.wines.setVintageYear(VintageId("v1"), 2019).err())
        assertEquals(WineError.InvalidYear(3000), phone.wines.setVintageYear(VintageId("v1"), 3000).err())
        assertEquals(2016, dao.getVintage("v1")!!.year)
    }

    @Test
    fun `stesso anno - nessuna modifica`() = runTest {
        phone.wines.setVintageYear(VintageId("v1"), 2016).ok()
        assertEquals("1", dao.getVintage("v1")!!.updatedAt)
    }
}
