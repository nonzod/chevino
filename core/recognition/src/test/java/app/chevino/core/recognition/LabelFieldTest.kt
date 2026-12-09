package app.chevino.core.recognition

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LabelFieldTest {
    private val parser = LabelParserTest.newParser()

    private fun line(text: String, top: Float, height: Float, field: LabelField? = null, left: Float = 100f, right: Float = 500f) =
        OcrLine(text, height, top, left, right, field)

    @Test
    fun `le righe prendono il campo del riquadro che ne contiene il centro`() {
        val page = OcrPage(listOf(line("FLEUR CARDINALE", 200f, 40f), line("2009", 400f, 20f)), 600, 800)
        val tagged = LabelFieldDetector.tagLines(
            page,
            listOf(
                FieldBox(LabelField.PRODUCER, 0.8f, Box(80f, 180f, 520f, 260f)),
                FieldBox(LabelField.VINTAGE, 0.5f, Box(80f, 380f, 520f, 440f)),
                FieldBox(LabelField.LOGO, 0.4f, Box(0f, 0f, 600f, 800f)),
            ),
        )
        assertEquals(LabelField.PRODUCER, tagged.lines[0].field)
        assertEquals(LabelField.VINTAGE, tagged.lines[1].field)
    }

    @Test
    fun `area del testo con margine, dentro l'immagine`() {
        val page = OcrPage(listOf(line("A", 100f, 50f, left = 100f, right = 300f), line("B", 300f, 50f, left = 150f, right = 500f)), 600, 400)
        val area = LabelFieldDetector.textArea(page)!!
        assertEquals(Box(68f, 80f, 532f, 370f), area)
        assertNull(LabelFieldDetector.textArea(OcrPage(listOf(OcrLine("x", 0f)), 10, 10)))
    }

    @Test
    fun `il produttore segnato dal detector vince sull'euristica`() {
        val g = parser.parse(
            OcrPage(
                listOf(
                    line("CHATEAU", 100f, 30f, LabelField.PRODUCER),
                    line("FLEUR CARDINALE", 140f, 60f, LabelField.PRODUCER),
                    line("GRAND CRU CLASSÉ", 220f, 20f, LabelField.QUALITY),
                    line("SAINT-ÉMILION", 260f, 20f, LabelField.APPELLATION),
                    line("2009", 300f, 20f, LabelField.VINTAGE),
                ),
            ),
        )
        assertEquals("Chateau Fleur Cardinale", g.producer)
        assertEquals(2009, g.vintage)
    }

    @Test
    fun `riga segnata ma piccola, annata o denominazione non diventa produttore`() {
        val g = parser.parse(
            OcrPage(
                listOf(
                    line("MONTE ALTO", 100f, 60f),
                    line("Barolo", 200f, 40f, LabelField.PRODUCER),
                    line("2015", 260f, 30f, LabelField.PRODUCER),
                    line("prodotto in Italia", 300f, 8f, LabelField.PRODUCER),
                ),
            ),
        )
        for (wrong in listOf("Barolo", "2015", "prodotto in Italia")) {
            assertTrue("produttore: ${g.producer}", !g.producer.contains(wrong, ignoreCase = true))
        }
    }
}

class FieldPhotoCasesTest {
    private val parser = LabelParserTest.newParser()

    private fun line(text: String, top: Float, height: Float, field: LabelField? = null) = OcrLine(text, height, top, 100f, 500f, field)

    @Test
    fun `la regione sotto il produttore non si aggiunge`() {
        val g = parser.parse(
            OcrPage(
                listOf(
                    line("LES CRÊTES", 300f, 80f, LabelField.PRODUCER),
                    line("VALLE D'AOSTA", 400f, 30f, LabelField.PRODUCER),
                    line("Chambave Moscato", 460f, 30f),
                ),
            ),
        )
        assertEquals("Les Crêtes", g.producer)
    }

    @Test
    fun `denominazione segnata come produttore viene ignorata`() {
        val g = parser.parse(
            OcrPage(
                listOf(
                    line("Chartron et Trébuchet", 100f, 40f),
                    line("CRÉMANT DE B BOURGOGNE", 200f, 40f, LabelField.PRODUCER),
                    line("BLANC DE NOIRS", 260f, 20f),
                ),
            ),
        )
        assertTrue("produttore: ${g.producer}", !g.producer.contains("Bourgogne", ignoreCase = true))
    }

    @Test
    fun `correzione della grafia solo con poche lettere diverse`() {
        val dict = WineDictionary(emptyList(), emptyList(), listOf(Producer("Podere ristella"), Producer("Les Crêtes")))
        assertNull(dict.closestProducer("Poderi Castellare"))
        assertEquals("Les Crêtes", dict.closestProducer("Lescrête")?.name)
    }

    @Test
    fun `riga segnata ma illeggibile non diventa produttore`() {
        val g = parser.parse(
            OcrPage(
                listOf(
                    line("(AsTELAR", 100f, 80f, LabelField.PRODUCER),
                    line("CHIANTI CLASSICO", 300f, 20f),
                    line("Poderi Castellare di Castellina", 400f, 10f),
                ),
            ),
        )
        assertTrue("produttore: ${g.producer}", !g.producer.contains("AsTELAR"))
    }
}
