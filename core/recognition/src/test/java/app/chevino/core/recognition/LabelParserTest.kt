package app.chevino.core.recognition

import app.chevino.core.model.WineColor
import app.chevino.core.model.WineStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class LabelParserTest {
    private val parser = newParser()

    companion object {
        fun newParser() = LabelParser(
            WineDictionary.fromJson(
                File("src/main/assets/denominations.json").readText(),
                File("src/main/assets/grapes.json").readText(),
                // Con i produttori veri: i casi qui sotto non devono cambiare.
                File("src/main/assets/producers.json").readText(),
            ),
            currentYear = 2026,
        )
    }

    @Test
    fun `frizzante scritto in etichetta vince sulla denominazione`() {
        val g = parser.parse(page("CASA COSTE PIANE" to 50f, "PROSECCO" to 30f, "DOC" to 10f, "FRIZZANTE" to 15f))
        assertEquals(WineColor.BIANCO, g.color)
        assertEquals(WineStyle.FRIZZANTE, g.style)
    }

    @Test
    fun `bollicine rosé e lambrusco`() {
        val rose = parser.parse(page("FRANCIACORTA" to 40f, "BELLAVISTA" to 60f, "ROSÉ" to 20f, "BRUT" to 15f))
        assertEquals(WineColor.ROSATO, rose.color)
        assertEquals(WineStyle.SPUMANTE, rose.style)
        val lambrusco = parser.parse(page("CLETO CHIARLI" to 50f, "LAMBRUSCO DI SORBARA" to 30f, "DOC" to 10f))
        assertEquals(WineColor.ROSSO, lambrusco.color)
        assertEquals(WineStyle.FRIZZANTE, lambrusco.style)
    }

    @Test
    fun `vino fermo da dizionario`() {
        val g = parser.parse(page("GAJA" to 60f, "BARBARESCO" to 30f, "DOCG" to 10f))
        assertEquals(WineColor.ROSSO, g.color)
        assertEquals(WineStyle.FERMO, g.style)
    }

    private fun page(vararg lines: Pair<String, Float>) = OcrPage(lines.map { OcrLine(it.first, it.second) })

    @Test
    fun `Barolo con produttore dall'imbottigliatore`() {
        val g = parser.parse(
            page(
                "BARTOLO MASCARELLO" to 60f,
                "BAROLO" to 80f,
                "DENOMINAZIONE DI ORIGINE CONTROLLATA E GARANTITA" to 15f,
                "2016" to 30f,
                "Imbottigliato all'origine dall'Az. Agr. Bartolo Mascarello - Barolo - Italia" to 10f,
                "14% vol" to 12f,
                "750 ml" to 12f,
            ),
        )
        assertEquals("Barolo DOCG", g.denomination)
        assertEquals("Piemonte", g.region)
        assertEquals("Italia", g.country)
        assertEquals(WineColor.ROSSO, g.color)
        assertEquals(2016, g.vintage)
        assertEquals("Bartolo Mascarello", g.name.ifBlank { g.producer })
        assertTrue(g.confidence >= LabelParser.LOW_CONFIDENCE)
    }

    @Test
    fun `IGT con nome di fantasia, produttore e vitigni`() {
        val g = parser.parse(
            page(
                "TIGNANELLO" to 80f,
                "MARCHESI ANTINORI" to 30f,
                "TOSCANA" to 20f,
                "INDICAZIONE GEOGRAFICA TIPICA" to 12f,
                "2019" to 25f,
                "Sangiovese, Cabernet Sauvignon, Cabernet Franc" to 10f,
                "Contiene solfiti" to 8f,
            ),
        )
        assertEquals("Tignanello", g.name)
        assertEquals("Marchesi Antinori", g.producer)
        assertEquals("Toscana IGT", g.denomination)
        assertEquals(listOf("Sangiovese", "Cabernet Sauvignon", "Cabernet Franc"), g.grapes)
        assertEquals(2019, g.vintage)
        assertEquals(WineColor.ROSSO, g.color)
    }

    @Test
    fun `Champagne riconosciuto come bollicine francese`() {
        val g = parser.parse(
            page(
                "CHAMPAGNE" to 40f,
                "BOLLINGER" to 70f,
                "SPECIAL CUVÉE" to 30f,
                "BRUT" to 20f,
                "AŸ - FRANCE" to 10f,
                "12% vol" to 10f,
            ),
        )
        assertEquals(WineColor.BIANCO, g.color)
        assertEquals(WineStyle.SPUMANTE, g.style)
        assertEquals("Champagne AOC", g.denomination)
        assertEquals("Francia", g.country)
        // Bollinger è nel dizionario dei produttori: il nome del vino è la riga sotto.
        assertEquals("Bollinger", g.producer)
        assertEquals("Special Cuvée", g.name)
    }

    @Test
    fun `Chateau di Bordeaux`() {
        val g = parser.parse(
            page(
                "CHÂTEAU MARGAUX" to 60f,
                "PREMIER GRAND CRU CLASSÉ" to 15f,
                "MARGAUX" to 25f,
                "APPELLATION MARGAUX CONTRÔLÉE" to 12f,
                "2015" to 30f,
                "MIS EN BOUTEILLE AU CHÂTEAU" to 10f,
            ),
        )
        assertEquals("Château Margaux", g.producer)
        assertEquals("Margaux AOC", g.denomination)
        assertEquals(2015, g.vintage)
        assertEquals(WineColor.ROSSO, g.color)
        assertEquals("Francia", g.country)
    }

    @Test
    fun `anno di fondazione ignorato`() {
        val g = parser.parse(
            page(
                "TENUTA SAN GUIDO" to 40f,
                "Dal 1944" to 20f,
                "Vendemmia 2018" to 15f,
                "BOLGHERI SASSICAIA" to 50f,
                "Denominazione di Origine Controllata" to 10f,
            ),
        )
        assertEquals(2018, g.vintage)
        assertEquals("Tenuta San Guido", g.producer)
        assertEquals("Bolgheri Sassicaia DOC", g.denomination)
    }

    @Test
    fun `Prosecco e nome con particella`() {
        val g = parser.parse(
            page(
                "BORTOLOMIOL" to 50f,
                "PROSECCO SUPERIORE" to 35f,
                "CONEGLIANO VALDOBBIADENE" to 20f,
                "DOCG" to 10f,
                "EXTRA DRY" to 15f,
            ),
        )
        assertEquals(WineColor.BIANCO, g.color)
        assertEquals(WineStyle.SPUMANTE, g.style)
        assertTrue(g.denomination, g.denomination.startsWith("Conegliano Valdobbiadene Prosecco") || g.denomination.startsWith("Prosecco Superiore"))
        assertEquals("Bortolomiol", g.name.ifBlank { g.producer })
    }

    @Test
    fun `retro completa il fronte`() {
        val front = parser.parse(page("GAJA" to 60f, "BARBARESCO" to 40f, "2017" to 20f))
        val back = parser.parse(
            page(
                "Barbaresco Denominazione di Origine Controllata e Garantita" to 12f,
                "Uve: 100% Nebbiolo" to 10f,
                "Prodotto e imbottigliato da Gaja Società Agricola s.s. Barbaresco Italia" to 10f,
            ),
        )
        val g = front.mergedWith(back)
        assertEquals("Barbaresco DOCG", g.denomination)
        assertEquals(listOf("Nebbiolo"), g.grapes)
        assertEquals(2017, g.vintage)
        assertEquals(WineColor.ROSSO, g.color)
        assertTrue(g.name == "Gaja" || g.producer == "Gaja")
    }

    @Test
    fun `smartCase`() {
        assertEquals("Barbera d'Asti", Text.smartCase("BARBERA D'ASTI"))
        assertEquals("Saint-Émilion", Text.smartCase("SAINT-ÉMILION"))
        assertEquals("Vino Nobile di Montepulciano", Text.smartCase("VINO NOBILE DI MONTEPULCIANO"))
        assertEquals("già Misto", Text.smartCase("già Misto"))
    }

    @Test
    fun `pagina vuota`() {
        val g = parser.parse(OcrPage(emptyList()))
        assertTrue(g.isEmpty)
        assertEquals(0f, g.confidence)
    }

    @Test
    fun `Château da solo su una riga si unisce al nome della tenuta`() {
        val g = parser.parse(
            page(
                "Château" to 50f,
                "LA FLEUR MORANGE" to 48f,
                "SAINT-ÉMILION GRAND CRU" to 30f,
                "Appellation Saint-Émilion Grand Cru Contrôlée" to 14f,
                "2015" to 60f,
                "Mis en bouteille au château" to 16f,
            ),
        )
        assertEquals("Château La Fleur Morange", g.producer)
        assertTrue("nome: ${g.name}", g.name.isBlank() || "Fleur" !in g.name)
        assertEquals(2015, g.vintage)
    }

    @Test
    fun `Grand Vin non è il nome del vino`() {
        val g = parser.parse(
            page(
                "GRAND VIN" to 40f,
                "CHÂTEAU MARGAUX" to 60f,
                "PREMIER GRAND CRU CLASSÉ" to 20f,
                "MARGAUX" to 30f,
                "APPELLATION MARGAUX CONTRÔLÉE" to 14f,
                "2010" to 40f,
            ),
        )
        assertEquals("CHÂTEAU MARGAUX".let { Text.smartCase(it) }, Text.smartCase(g.producer))
        assertTrue("nome: ${g.name}", g.name.isBlank() || !g.name.contains("Grand", ignoreCase = true))
    }

    @Test
    fun `Domaine de la su una riga e tenuta sotto`() {
        val g = parser.parse(
            page(
                "DOMAINE DE LA" to 30f,
                "ROMANÉE-CONTI" to 34f,
                "LA TÂCHE" to 60f,
                "2018" to 30f,
            ),
        )
        assertEquals("Domaine de la Romanée-Conti", g.producer)
        assertEquals("La Tâche", Text.smartCase(g.name))
    }
}

class ProducerPrefixTest {
    private val parser = LabelParserTest.newParser()

    private fun page(vararg lines: Pair<String, Float>) = OcrPage(lines.map { OcrLine(it.first, it.second) })

    @Test
    fun `azienda agraria in piccolo è il produttore, il nome grande è il vino`() {
        val g = parser.parse(page("SASSO ROSSO" to 60f, "Toscana IGT" to 20f, "2020" to 25f, "Azienda Agraria Bianchi" to 12f))
        assertEquals("Azienda Agraria Bianchi", g.producer)
        assertEquals("Sasso Rosso", Text.smartCase(g.name))
    }

    @Test
    fun `abbreviazioni Az Agr e Coop`() {
        assertEquals("Az. Agr. Rossi Mario", parser.parse(page("Vigna Alta" to 50f, "Az. Agr. Rossi Mario" to 14f)).producer)
        assertEquals("Coop. Valli Unite", parser.parse(page("Ottavio Rube" to 50f, "Coop. Valli Unite" to 14f)).producer)
        assertEquals("Cantina Sociale di Cembra", parser.parse(page("Müller Thurgau" to 40f, "Cantina Sociale di Cembra" to 15f)).producer)
    }
}

class MarkedDenominationTest {
    private val parser = LabelParserTest.newParser()

    private fun page(vararg lines: Pair<String, Float>) = OcrPage(lines.map { OcrLine(it.first, it.second) })

    @Test
    fun `denominazione fuori dizionario con sigla sulla stessa riga`() {
        val g = parser.parse(page("Serrabolla" to 60f, "Vallagarina I.G.T." to 20f, "Azienda Agricola Rossi" to 12f))
        assertEquals("Vallagarina IGT", g.denomination)
        assertEquals("Serrabolla", g.name)
    }

    @Test
    fun `dicitura per esteso sotto il nome della zona`() {
        val g = parser.parse(page("MONTE ALTO" to 60f, "CASTEL DEL MONTE" to 22f, "Denominazione di Origine Controllata" to 12f, "2021" to 20f))
        assertEquals("Castel del Monte DOC", g.denomination)
        assertEquals("Monte Alto", Text.smartCase(g.name))
    }

    @Test
    fun `il vitigno non è la denominazione`() {
        val g = parser.parse(page("Pinot Nero" to 40f, "Ca' dei Frati" to 50f))
        assertTrue("denominazione: ${g.denomination}", g.denomination.isBlank())
    }
}

class FixProducerNameTest {
    @Test
    fun `Château da solo diventa produttore completo`() {
        assertEquals("Château La Fleur Morange" to "", LabelRecognizer.fixProducerName("Château", "La Fleur Morange"))
        assertEquals("Château Margaux" to "", LabelRecognizer.fixProducerName("", "Château Margaux"))
        assertEquals("Domaine de la Romanée-Conti" to "", LabelRecognizer.fixProducerName("Domaine de la", "Romanée-Conti"))
        assertEquals("Tenuta San Guido" to "Sassicaia", LabelRecognizer.fixProducerName("Tenuta San Guido", "Sassicaia"))
    }

    @Test
    fun `forme societarie senza nome`() {
        for (s in listOf("Azienda Agricola", "Az. Agr.", "Coop.", "Società Agricola", "Cantina Sociale", "AZIENDA AGRARIA")) {
            assertTrue(s, LabelRecognizer.isBareLegalForm(s))
        }
        for (s in listOf("Azienda Agricola Rossi", "Coop. Valli Unite", "Tenuta San Guido")) {
            assertTrue(s, !LabelRecognizer.isBareLegalForm(s))
        }
    }
}

class KnownProducerTest {
    private val base = File("src/main/assets/denominations.json").readText() to File("src/main/assets/grapes.json").readText()
    private val dict = WineDictionary(
        WineDictionary.fromJson(base.first, base.second).denominations.map { it.second },
        WineDictionary.fromJson(base.first, base.second).grapes.map { it.second },
        listOf(
            Producer("Bartolo Mascarello"), Producer("Gaja"), Producer("Az. Agr. Elio Grasso"),
            Producer("Barolo"), Producer("Nebbiolo"), Producer("Ca' dei Frati"), Producer("Vietti"),
        ),
    )
    private val parser = LabelParser(dict, currentYear = 2026)

    private fun page(vararg lines: Pair<String, Float>) = OcrPage(lines.map { OcrLine(it.first, it.second) })

    @Test
    fun `produttore noto trovato senza parole chiave`() {
        val g = parser.parse(page("GAJA" to 60f, "BARBARESCO" to 30f, "DOCG" to 10f, "2019" to 20f))
        assertEquals("Gaja", g.producer)
    }

    @Test
    fun `produttore noto aumenta la confidenza`() {
        val withDict = parser.parse(page("VIETTI" to 60f, "PERBACCO" to 40f, "LANGHE NEBBIOLO" to 20f))
        val without = LabelParser(WineDictionary(dict.denominations.map { it.second }, dict.grapes.map { it.second }), 2026)
            .parse(page("VIETTI" to 60f, "PERBACCO" to 40f, "LANGHE NEBBIOLO" to 20f))
        assertEquals("Vietti", withDict.producer)
        assertTrue("${withDict.confidence} > ${without.confidence}", withDict.confidence > without.confidence)
    }

    @Test
    fun `lettera sbagliata dall'OCR corretta con la grafia nota`() {
        val g = parser.parse(
            page(
                "BAROLO" to 80f,
                "DENOMINAZIONE DI ORIGINE CONTROLLATA E GARANTITA" to 15f,
                "Imbottigliato all'origine dall'Az. Agr. Bartolo Mascarelo - Barolo - Italia" to 10f,
            ),
        )
        assertEquals("Bartolo Mascarello", g.producer)
    }

    @Test
    fun `nome diverso non viene corretto`() {
        assertEquals(null, dict.closestProducer("Bartolo Rinaldi"))
        assertEquals(null, dict.closestProducer("Gajo"))
        assertEquals("Bartolo Mascarello", dict.closestProducer("Bartolo Mascarelo")?.name)
        assertEquals("Az. Agr. Elio Grasso", dict.closestProducer("Elio Graso")?.name)
    }

    @Test
    fun `denominazioni e vitigni non sono produttori`() {
        assertEquals(null, dict.matchProducer(Text.normalize("Barolo DOCG")))
        assertEquals(null, dict.matchProducer(Text.normalize("Nebbiolo d'Alba")))
        assertEquals("Ca' dei Frati", dict.matchProducer(Text.normalize("CA' DEI FRATI"))?.name)
    }

    @Test
    fun `nome noto altrove non sostituisce il produttore delle regole`() {
        val g = parser.parse(page("Tenuta Rossi" to 60f, "GAJA" to 20f, "Barbaresco" to 30f))
        assertEquals("Tenuta Rossi", g.producer)
    }
}

class SingleWordProducerTest {
    private val dict = WineDictionary(emptyList(), emptyList(), listOf(Producer("Masi"), Producer("Tenuta Frescobaldi")))
    private val parser = LabelParser(dict, currentYear = 2026)
    private fun page(vararg lines: Pair<String, Float>) = OcrPage(lines.map { OcrLine(it.first, it.second) })

    @Test
    fun `nome di una parola dentro una frase non vale`() {
        val g = parser.parse(page("Vino ottenuto da uve masi raccolte a mano" to 20f))
        assertTrue("produttore: ${g.producer}", g.producer.isBlank())
    }

    @Test
    fun `nome di una parola da solo sulla riga vale`() {
        assertEquals("Masi", parser.parse(page("MASI" to 60f, "Costasera" to 30f)).producer)
    }

    @Test
    fun `nome di più parole vale anche dentro una frase`() {
        val g = parser.parse(page("prodotto da Tenuta Frescobaldi in Toscana" to 20f))
        assertEquals("Tenuta Frescobaldi", g.producer)
    }
}
