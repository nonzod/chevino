package app.chevino.core.recognition

import app.chevino.core.common.Similarity

/**
 * Unisce la lettura del modello AI con quella dell'OCR. L'AI legge meglio produttore e nome (corsivi, caratteri
 * decorativi); l'OCR completa ciò che manca. Non dipende da Android: si testa con semplici letture.
 */
class AiMerger(private val dictionary: WineDictionary, private val parser: LabelParser) {

    /** [ocr]: lettura con OCR e regole della stessa etichetta. */
    fun merge(ai: LabelGuess, ocr: LabelGuess): LabelGuess =
        normalize(ai).withProducerFrom(ocr).withDenominationFromName().withDenominationFrom(ocr).withOfficialPlace().withWineName().withoutRejectedYear(ocr).withReadGrapes(ocr).mergedWith(ocr)

    /** Come [merge], per la verifica: i campi che l'AI lascia vuoti restano vuoti. */
    fun check(ai: LabelGuess, proposed: LabelGuess, ocr: LabelGuess): LabelGuess =
        normalize(ai).withProducerFrom(proposed).withProducerFrom(ocr).withDenominationFromName().withDenominationFrom(ocr).withOfficialPlace().withWineName().withoutRejectedYear(ocr)
            .withReadGrapes(ocr, keep = proposed.grapes)

    /** Allinea la risposta del modello al dizionario: denominazione ufficiale, regione, paese, tipo. */
    internal fun normalize(ai: LabelGuess): LabelGuess {
        val fromDict = if (ai.denomination.isBlank()) LabelGuess()
        else parser.parse(OcrPage(listOf(OcrLine(ai.denomination, 1f))))
        // La denominazione vale solo se è nel dizionario o porta la sua classe (DOC, DOCG, IGT, AOC…):
        // così non passano il nome del vino o un vitigno messi al suo posto.
        val denomination = fromDict.denomination.takeUnless {
            Text.normalize(it) == Text.normalize(ai.name) && !CLASS_SUFFIX.containsMatchIn(it)
        }.orEmpty()
        val known = dictionary.grapes.map { it.second.name }
        val (aiProducer, name) = LabelRecognizer.fixProducerName(Text.smartCase(ai.producer), Text.smartCase(ai.name))
        // Il modello sbaglia a volte qualche lettera di un nome noto: si prende la grafia del dizionario.
        val producer = aiProducer.takeIf { it.isNotBlank() }?.let { dictionary.closestProducer(it)?.name } ?: aiProducer
        return ai.copy(
            producer = producer,
            name = name,
            denomination = denomination,
            region = ai.region.ifBlank { fromDict.region },
            country = ai.country.ifBlank { fromDict.country }.let { COUNTRIES[Text.normalize(it)] ?: it },
            color = ai.color ?: fromDict.color,
            style = ai.style ?: fromDict.style,
            grapes = ai.grapes.map { g -> known.firstOrNull { Text.normalize(it) == Text.normalize(g) } ?: Text.smartCase(g) },
            confidence = maxOf(ai.confidence, 0.7f),
        )
    }

    /**
     * Se il modello ha dato come produttore solo la forma societaria ("Azienda Agricola", "Coop."),
     * si usa il produttore completo di [other] quando lo contiene o la estende.
     */
    private fun LabelGuess.withProducerFrom(other: LabelGuess): LabelGuess {
        if (!LabelRecognizer.isBareLegalForm(producer)) return this
        val candidate = other.producer.trim()
        if (candidate.isBlank() || LabelRecognizer.isBareLegalForm(candidate)) return this
        return copy(producer = candidate)
    }

    /** Il modello ha scritto la denominazione solo come nome ("Barbaresco") e al suo posto altro ("Neive-Italia"). */
    private fun LabelGuess.withDenominationFromName(): LabelGuess {
        if (dictionary.denominationKey(denomination) != null) return this
        val nameNorm = Text.normalize(name)
        if (nameNorm.isEmpty() || dictionary.denominationKey(name) != nameNorm) return this
        val official = parser.parse(OcrPage(listOf(OcrLine(name, 1f))))
        return copy(
            denomination = official.denomination,
            region = official.region.ifBlank { region },
            country = official.country.ifBlank { country },
        )
    }

    /**
     * Vince la denominazione presente nel dizionario. Se lo sono tutte e due vale la più precisa
     * ("Crémant de Bourgogne" su "Bourgogne"); se sono diverse vale quella dell'OCR, che l'ha letta
     * alla lettera, mentre il modello a volte la deduce.
     */
    private fun LabelGuess.withDenominationFrom(ocr: LabelGuess): LabelGuess {
        val aiKey = dictionary.denominationKey(denomination)
        val ocrKey = dictionary.denominationKey(ocr.denomination)
        val useOcr = when {
            ocr.denomination.isBlank() -> false
            denomination.isBlank() -> true
            ocrKey == null -> false
            aiKey == null -> true
            else -> Text.findWord(aiKey, ocrKey) < 0
        }
        if (!useOcr) return this
        return copy(
            denomination = ocr.denomination,
            region = region.ifBlank { ocr.region },
            country = country.ifBlank { ocr.country },
        )
    }

    /** Con una denominazione nota regione e paese sono i suoi: il modello scrive "Chianti" e "Italy". */
    private fun LabelGuess.withOfficialPlace(): LabelGuess {
        if (dictionary.denominationKey(denomination) == null) return this
        val official = parser.parse(OcrPage(listOf(OcrLine(denomination, 1f))))
        return copy(region = official.region.ifBlank { region }, country = official.country.ifBlank { country })
    }

    /**
     * Un vino senza un nome proprio si chiama come la sua denominazione ("Saint-Véran", "Crémant de Bourgogne"),
     * col vitigno se sull'etichetta c'è solo quello ("Langhe Nebbiolo"). Il modello in questi casi
     * lascia il nome vuoto, ripete il produttore o scrive il solo vitigno.
     */
    private fun LabelGuess.withWineName(): LabelGuess {
        val place = denomination.replace(CLASS_SUFFIX, "").trim()
        if (place.isEmpty() || dictionary.denominationKey(place) == null) return this
        val nameNorm = Text.normalize(name)
        val grape = dictionary.grapes.firstOrNull { it.first == nameNorm }?.second
        return when {
            nameNorm.isEmpty() || Text.findWord(Text.normalize(producer), nameNorm) >= 0 -> copy(name = place)
            grape == null -> this
            Text.findWord(Text.normalize(place), nameNorm) >= 0 -> copy(name = place)
            else -> copy(name = "$place ${grape.name}")
        }
    }

    /** Un anno che le regole hanno letto e scartato (premio, "dal 1950") non torna come annata tramite l'AI. */
    private fun LabelGuess.withoutRejectedYear(ocr: LabelGuess): LabelGuess =
        if (vintage != null && ocr.vintage == null && vintage.toString() in ocr.rawText) copy(vintage = null) else this

    /**
     * Solo i vitigni scritti sull'etichetta (nel testo dell'OCR, nel nome o nella denominazione) o già in [keep]:
     * il modello li deduce volentieri dalla zona, e sbaglia ("Grenache" su un Valpolicella).
     */
    private fun LabelGuess.withReadGrapes(ocr: LabelGuess, keep: List<String> = emptyList()): LabelGuess {
        val written = words("${ocr.rawText} $name $denomination")
        val kept = keep.map(Text::normalize)
        return copy(
            grapes = grapes.filter { g ->
                val norm = Text.normalize(g)
                val isPlace = dictionary.denominationKey(norm) == norm && dictionary.grapes.none { it.first == norm }
                norm in kept || !isPlace && words(g).let { w -> w.isNotEmpty() && w.all { part -> written.any { sameWord(part, it) } } }
            },
        )
    }

    private fun words(s: String) = Text.normalize(s).split(Regex("[^\\p{L}]+")).filter { it.length > 1 }

    /** Nelle parole lunghe si ammette una lettera letta male dall'OCR. */
    private fun sameWord(a: String, b: String) = a == b || (minOf(a.length, b.length) >= 6 && Similarity.levenshtein(a, b) <= 1)

    private companion object {
        /** Paesi come li scrive a volte il modello, nella grafia del dizionario. */
        val COUNTRIES = mapOf(
            "italy" to "Italia", "france" to "Francia", "spain" to "Spagna", "espana" to "Spagna", "portugal" to "Portogallo",
            "germany" to "Germania", "deutschland" to "Germania", "austria" to "Austria", "osterreich" to "Austria",
        )
        val CLASS_SUFFIX = Regex("\\b(DOCG|DOCa|DOC|IGT|IGP|DOP|AOC|AOP|DO|AVA)\\b")
    }
}
