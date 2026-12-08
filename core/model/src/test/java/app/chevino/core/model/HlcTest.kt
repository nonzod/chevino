package app.chevino.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HlcTest {

    @Test
    fun `encode e decode sono inversi`() {
        val h = Hlc(1_733_400_000_000, 42, "abc123")
        assertEquals(h, Hlc.decode(h.encode()))
    }

    @Test
    fun `ordine delle stringhe uguale all'ordine logico`() {
        val a = Hlc(999, 5, "a")
        val b = Hlc(1_000, 0, "a")
        val c = Hlc(1_000, 1, "a")
        assertTrue(a < b && b < c)
        assertTrue(a.encode() < b.encode() && b.encode() < c.encode())
    }

    @Test
    fun `now resta monotono anche se l'orologio va indietro`() {
        var wall = 1_000L
        val clock = HlcClock("n1") { wall }
        val first = clock.now()
        wall = 500
        val second = clock.now()
        assertTrue(second > first)
    }

    @Test
    fun `receive supera il timestamp remoto`() {
        val clock = HlcClock("n1") { 1_000L }
        val remote = Hlc(5_000, 7, "n2")
        assertTrue(clock.receive(remote))
        assertTrue(clock.now() > remote)
    }

    @Test
    fun `un orologio remoto troppo avanti viene ignorato`() {
        val clock = HlcClock("n1", wallClock = { 1_000L }, maxDriftMillis = 10_000)
        val farFuture = Hlc(1_000_000, 0, "n2")
        assertFalse(clock.receive(farFuture))
        assertTrue(clock.now() < farFuture)
    }

    @Test
    fun `decodeOrNull rifiuta i timestamp malformati`() {
        assertNull(Hlc.decodeOrNull("abc"))
        assertNull(Hlc.decodeOrNull("1-2"))
        assertEquals(Hlc(5, 1, "n"), Hlc.decodeOrNull(Hlc(5, 1, "n").encode()))
    }

    @Test
    fun `gli id sono validi e distinti`() {
        val ids = List(1_000) { Ids.newId() }
        assertTrue(ids.all(Ids::isValid))
        assertEquals(1_000, ids.toSet().size)
    }
}
