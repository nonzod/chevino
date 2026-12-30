package app.chevino.core.recognition

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

/** Letture vere: OCR sul Pixel 8a e risposte di Qwen3-VL sulle foto di prova (dicembre 2026). */
class AiMergerTest {
    private fun asset(name: String) = File("src/main/assets/$name").readText()
    private val dict = WineDictionary.fromJson(asset("denominations.json"), asset("grapes.json"), asset("producers.json"))
    private val parser = LabelParser(dict, currentYear = 2026)
    private val merger = AiMerger(dict, parser)

    private fun ai(producer: String, name: String, denomination: String, vararg grapes: String) =
        LabelGuess(producer = producer, name = name, denomination = denomination, grapes = grapes.toList(), confidence = 0.8f)

    @Test
    fun `la denominazione storpiata dall'OCR non sostituisce quella dell'AI`() {
        val g = merger.merge(ai("Francone", "Starderi", "Barbaresco"), LabelGuess(producer = "Franco One", denomination = "oarbaresco DOCG", vintage = 2021))
        assertEquals("Barbaresco DOCG", g.denomination)
        assertEquals("Francone", g.producer)
        assertEquals(2021, g.vintage)
    }

    @Test
    fun `fra due denominazioni note vale la più precisa, se diverse quella letta dall'OCR`() {
        val cremant = ai("Chartron et Trébuchet", "", "Crémant de Bourgogne")
        assertEquals("Crémant de Bourgogne AOC", merger.merge(cremant, LabelGuess(denomination = "Bourgogne AOC")).denomination)
        assertEquals("Torgiano Rosso Riserva DOCG", merger.merge(ai("Lungarotti", "Rubesco", "Torgiano"), LabelGuess(denomination = "Torgiano Rosso Riserva DOCG")).denomination)
        assertEquals("Barolo DOCG", merger.merge(ai("Rossi", "Bussia", "Barbaresco"), LabelGuess(denomination = "Barolo DOCG")).denomination)
    }

    @Test
    fun `senza un nome proprio il vino si chiama come la denominazione`() {
        assertEquals("Saint-Véran", merger.merge(ai("Gilles Guerrin", "", "Saint-Véran"), LabelGuess(name = "Tvéran")).name)
        assertEquals("Crémant de Bourgogne", merger.merge(ai("Chartron et Trébuchet", "", "Crémant de Bourgogne"), LabelGuess()).name)
        // Il modello ripete il produttore al posto del nome.
        assertEquals("Chianti Classico", merger.merge(ai("Poderi Castellare di Castellina", "Castellare di Castellina", "Chianti Classico"), LabelGuess()).name)
    }

    @Test
    fun `la denominazione scritta solo come nome si riconosce`() {
        val g = merger.merge(ai("F.lli Cigliuti", "Barbaresco", "Neive-Italia"), LabelGuess(denomination = "oarbaresco DOCG"))
        assertEquals("Barbaresco DOCG", g.denomination)
        assertEquals("Piemonte", g.region)
        // Un nome proprio che non è una denominazione non la cambia.
        assertEquals("", merger.merge(ai("Tenimenti Spinsanti", "Sassòne", "Sassòne"), LabelGuess()).denomination)
    }

    @Test
    fun `regione e paese sono quelli della denominazione`() {
        val chianti = ai("Castellare di Castellina", "", "Chianti Classico").copy(region = "Chianti", country = "Italy")
        val g = merger.merge(chianti, LabelGuess(denomination = "Chianti Classico DOCG", region = "Toscana", country = "Italia"))
        assertEquals("Toscana" to "Italia", g.region to g.country)
        assertEquals("Toscana" to "Italia", merger.check(chianti, LabelGuess(), LabelGuess()).let { it.region to it.country })
        // Senza denominazione resta la regione del modello, col paese scritto come nel dizionario.
        val sassone = merger.merge(ai("Tenimenti Spinsanti", "Sassòne", "").copy(region = "Marche", country = "Italy"), LabelGuess())
        assertEquals("Marche" to "Italia", sassone.region to sassone.country)
    }

    @Test
    fun `solo il vitigno come nome - si unisce alla denominazione`() {
        val g = merger.merge(ai("Cascina Fonda", "Nebbiolo", "Langhe", "Nebbiolo"), LabelGuess(name = "scina nda", denomination = "Langhe DOC", rawText = "LANGHE\nNEBBIOLO"))
        assertEquals("Langhe Nebbiolo", g.name)
        assertEquals(listOf("Nebbiolo"), g.grapes)
    }

    @Test
    fun `un nome proprio resta com'è`() {
        assertEquals("Serraboella", merger.merge(ai("F.lli Cigliuti", "Serraboella", "Barbaresco"), LabelGuess()).name)
        assertEquals("Sassòne", merger.merge(ai("Tenimenti Spinsanti", "Sassòne", ""), LabelGuess()).name)
    }

    @Test
    fun `i vitigni non scritti sull'etichetta si scartano`() {
        val valpolicella = ai("Valpantena", "Torre del Falasco", "Valpolicella Ripasso", "Grenache", "Syrah")
        assertEquals(emptyList<String>(), merger.merge(valpolicella, LabelGuess(rawText = "VALPOLICELLA\nRIPASSO")).grapes)
        // Una zona non è un vitigno, anche se è scritta.
        assertEquals(emptyList<String>(), merger.merge(ai("Francone", "Starderi", "Barbaresco", "Barbaresco"), LabelGuess(rawText = "Barbaresco")).grapes)
        // Una lettera letta male dall'OCR si perdona; nella verifica i vitigni già nel modulo restano.
        assertEquals(listOf("Pinot Noir"), merger.merge(ai("Chartron", "", "Crémant de Bourgogne", "Pinot Noir"), LabelGuess(rawText = "PINOT NOIR")).grapes)
        assertEquals(listOf("Nebbiolo"), merger.merge(ai("Fonda", "", "Langhe", "Nebbiolo"), LabelGuess(rawText = "NEBBIOL0\nNEBBIOLI")).grapes)
        assertEquals(listOf("Syrah"), merger.check(valpolicella, LabelGuess(grapes = listOf("Syrah")), LabelGuess()).grapes)
    }

    private fun lines(vararg text: String) = OcrPage(text.mapIndexed { i, t -> OcrLine(t, 40f, top = i * 50f) })

    @Test
    fun `e garantita su una riga a parte non è una denominazione`() {
        for (second in listOf("E GARANTITA", "E GARANTTA")) {
            val g = parser.parse(lines("DENOMINAZIONE DI ORIGINE CONTROLLATA", second, "SERRABOELLA 2022"))
            assertEquals("", g.denomination)
            assertEquals(2022, g.vintage)
        }
    }

    @Test
    fun `l'anno di un premio non è l'annata`() {
        val g = parser.parse(lines("VALPOLICELLA RIPASSO", "Valpantena", "CAMBERO ROSS0", "BEREBENE", "2025", "VALPOLICELLA"))
        assertEquals(null, g.vintage)
        // Il modello lo riceve nel testo dell'OCR e a volte lo ripete.
        val ai = ai("Cantina Valpantena", "Torre del Falasco", "Valpolicella Ripasso").copy(vintage = 2025)
        assertEquals(null, merger.merge(ai, g).vintage)
        assertEquals(2025, merger.merge(ai, LabelGuess()).vintage)
    }
}
