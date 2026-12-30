package app.chevino.core.llm

import app.chevino.core.model.WineColor
import app.chevino.core.model.WineStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VlmParseTest {
    @Test
    fun `risposta reale del modello in blocco json`() {
        val answer = """
            ```json
            {
                "producer": "Tenuta San Guido",
                "name": "Sassicaia",
                "denomination": "Bolgheri Sassicaia",
                "region": "Bolgheri",
                "country": "Italy",
                "color": "red",
                "style": "still",
                "vintage": 2019,
                "grapes": ["Cabernet Sauvignon", "Cabernet Franc"]
            }
            ```
        """.trimIndent()
        val g = VlmLabelFallback.parse(answer, currentYear = 2026)!!
        assertEquals("Tenuta San Guido", g.producer)
        assertEquals("Sassicaia", g.name)
        assertEquals(WineColor.ROSSO, g.color)
        assertEquals(WineStyle.FERMO, g.style)
        assertEquals(2019, g.vintage)
        assertEquals(listOf("Cabernet Sauvignon", "Cabernet Franc"), g.grapes)
    }

    @Test
    fun `campi vuoti, annate assurde e testo non json`() {
        val g = VlmLabelFallback.parse("""{"producer":"Gaja","name":"","vintage":"3019","color":"unknown","style":"sparkling","grapes":"Nebbiolo"}""", 2026)!!
        assertEquals("Gaja", g.producer)
        assertNull(g.vintage)
        assertNull(g.color)
        assertEquals(WineStyle.SPUMANTE, g.style)
        assertEquals(listOf("Nebbiolo"), g.grapes)
        assertNull(VlmLabelFallback.parse("Non riesco a leggere l'etichetta."))
        assertNull(VlmLabelFallback.parse("""{"producer":"","name":""}"""))
    }

    @Test
    fun `JSON chiuso male - si tengono i campi leggibili`() {
        // Risposte vere di Qwen3-VL 2B sul Pixel 8a.
        val quote = VlmLabelFallback.parse("""{"producer":"Les Crêtes","name":"Chambave Moscato","denomination":"Valle d'Aosta","color":"white","vintage":0,"grapes":["Moscato"]"}""", 2026)!!
        assertEquals("Les Crêtes", quote.producer)
        assertEquals("Valle d'Aosta", quote.denomination)
        assertEquals(listOf("Moscato"), quote.grapes)
        val noBrace = VlmLabelFallback.parse("""{"producer":"Azienda Agricola Flli Cigliati","name":"Barbaresco","vintage":2022,"grapes":["Barbaretto"]》""", 2026)!!
        assertEquals("Azienda Agricola Flli Cigliati", noBrace.producer)
        assertEquals(2022, noBrace.vintage)
        assertEquals(null, VlmLabelFallback.parse("{ non saprei", 2026))
    }
}
