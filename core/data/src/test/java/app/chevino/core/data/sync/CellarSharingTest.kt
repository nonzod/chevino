package app.chevino.core.data.sync

import app.chevino.core.data.testing.TestPhone
import app.chevino.core.data.testing.err
import app.chevino.core.data.testing.ok
import app.chevino.core.model.CellarError
import app.chevino.core.model.CellarId
import app.chevino.core.model.UserId
import app.chevino.core.model.WineDraft
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Cantine che passano da personali a condivise e viceversa, anche tra due telefoni. */
@RunWith(RobolectricTestRunner::class)
class CellarSharingTest {
    private val anna = TestPhone("aaaa")
    private val bruno = TestPhone("bbbb")
    private val brunoId = UserId("bbbb")

    @After fun tearDown() { anna.close(); bruno.close() }

    private suspend fun sync() {
        val fromA = anna.merge.export("bbbb")
        val fromB = bruno.merge.export("aaaa")
        bruno.merge.apply(fromA)
        anna.merge.apply(fromB)
    }

    private suspend fun TestPhone.visible() = cellars.observeCellars().first()
    private suspend fun TestPhone.addBottles(cellar: CellarId, n: Int) {
        val wine = wines.saveWine(null, WineDraft("Gaja", "Barbaresco")).ok()
        cellars.addBottles(cellar, wines.addVintage(wine, 2017).ok(), emptyList(), n).ok()
    }

    @Test
    fun `una personale diventa condivisa con le sue bottiglie`() = runTest {
        val id = anna.cellars.createCellar("Casa", shared = false).ok()
        anna.addBottles(id, 3)
        sync()
        assertTrue(bruno.visible().isEmpty())

        anna.cellars.setShared(id, true).ok()
        anna.cellars.setMember(id, brunoId, true)
        sync()
        assertEquals(listOf(id), bruno.visible().map { it.id })
        assertEquals(3, bruno.cellars.observeStock().first().single().quantity)
    }

    @Test
    fun `condivisa con qualcuno non diventa personale`() = runTest {
        val id = anna.cellars.createCellar("Insieme", shared = true).ok()
        anna.cellars.setMember(id, brunoId, true)
        assertEquals(CellarError.HasMembers, anna.cellars.setShared(id, false).err())
        assertTrue(anna.visible().single().shared)

        anna.cellars.setMember(id, brunoId, false)
        anna.cellars.setShared(id, false).ok()
        assertFalse(anna.visible().single().shared)
    }

    @Test
    fun `tornata personale sparisce dall'amico tolto e non riceve più le sue modifiche`() = runTest {
        val id = anna.cellars.createCellar("Insieme", shared = true).ok()
        anna.cellars.setMember(id, brunoId, true)
        sync()
        assertEquals(1, bruno.visible().size)

        anna.cellars.setMember(id, brunoId, false)
        anna.cellars.setShared(id, false).ok()
        // Bruno non lo sa ancora: rinomina la cantina e ci mette delle bottiglie.
        bruno.cellars.rename(id, "Nostra").ok()
        bruno.addBottles(id, 6)
        sync()

        assertTrue(bruno.visible().isEmpty())
        val mine = anna.visible().single()
        assertEquals("Insieme" to false, mine.name to mine.shared)
        assertTrue(anna.cellars.observeStock().first().isEmpty())
        // A Bruno non arrivano né il contenuto né lo stato della cantina personale.
        val sent = anna.merge.export("bbbb")
        assertTrue(sent.cellars.isEmpty() && sent.movements.isEmpty())
        assertEquals(listOf("bbbb"), sent.members.map { it.userId })
    }

    @Test
    fun `chi resta solo in una cantina altrui la fa propria e la ritrova nel backup`() = runTest {
        val id = anna.cellars.createCellar("Insieme", shared = true).ok()
        anna.cellars.setMember(id, brunoId, true)
        sync()
        bruno.cellars.setMember(id, UserId("aaaa"), false)
        bruno.cellars.setShared(id, false).ok()

        val newPhone = TestPhone("bbbb")
        newPhone.merge.apply(bruno.merge.export(peerUserId = null))
        assertEquals(listOf(id), newPhone.visible().map { it.id })
        newPhone.close()
    }

    @Test
    fun `la cantina predefinita nasce solo se non ce n'è nessuna`() = runTest {
        anna.cellars.ensureDefaultCellar("La mia cantina")
        anna.cellars.setShared(anna.visible().single().id, true).ok()
        anna.cellars.ensureDefaultCellar("La mia cantina")
        assertEquals(1, anna.visible().size)
    }
}
