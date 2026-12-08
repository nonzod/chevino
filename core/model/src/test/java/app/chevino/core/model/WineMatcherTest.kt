package app.chevino.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sqrt

class WineMatcherTest {
    private fun unit(vararg v: Float): FloatArray {
        val n = sqrt(v.sumOf { (it * it).toDouble() }).toFloat()
        return FloatArray(v.size) { v[it] / n }
    }

    private val barolo = IndexedWine(WineId("w1"), "Bartolo Mascarello", "Barolo", "Barolo DOCG", "", listOf(unit(1f, 0f, 0f)))
    private val tignanello = IndexedWine(WineId("w2"), "Marchesi Antinori", "Tignanello", "Toscana IGT", "", listOf(unit(0f, 1f, 0f)))
    private val matcher = WineMatcher(listOf(barolo, tignanello))

    @Test
    fun `testo del produttore basta`() {
        val hits = matcher.match("BARTOLO MASCARELLO\nBAROLO\n2016\n14% vol", null)
        assertEquals(WineId("w1"), hits.first().wineId)
        assertEquals(1, hits.size)
    }

    @Test
    fun `immagine simile senza testo`() {
        val hits = matcher.match(null, unit(0.05f, 1f, 0.1f))
        assertEquals(listOf(WineId("w2")), hits.map { it.wineId })
    }

    @Test
    fun `immagine lontana e testo assente non trovano nulla`() {
        assertTrue(matcher.match("", unit(0f, 0f, 1f)).isEmpty())
    }

    @Test
    fun `testo e immagine concordi alzano il punteggio`() {
        val onlyText = matcher.match("Tignanello Antinori", null).first().score
        val both = matcher.match("Tignanello Antinori", unit(0f, 1f, 0f)).first().score
        assertTrue(both > onlyText)
    }

    @Test
    fun `serializzazione embedding`() {
        val v = unit(0.3f, -0.2f, 0.9f)
        val back = Embeddings.fromBytes(Embeddings.toBytes(v))
        assertEquals(v.toList(), back.toList())
        assertEquals(1f, Embeddings.cosine(v, back), 1e-5f)
    }
}
