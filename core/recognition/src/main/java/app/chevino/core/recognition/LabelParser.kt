package app.chevino.core.recognition

import app.chevino.core.model.WineColor
import app.chevino.core.model.WineStyle

/**
 * Una riga di testo riconosciuta, con altezza e posizione in pixel dell'immagine.
 * [field]: il campo dell'etichetta in cui cade la riga, se il detector dei campi l'ha trovato.
 */
data class OcrLine(
    val text: String,
    val height: Float,
    val top: Float = 0f,
    val left: Float = 0f,
    val right: Float = 0f,
    val field: LabelField? = null,
) {
    val bottom: Float get() = top + height
}

/** [width] e [height]: dimensioni dell'immagine letta, 0 se sconosciute. */
data class OcrPage(val lines: List<OcrLine>, val width: Int = 0, val height: Int = 0) {
    val text: String get() = lines.joinToString("\n") { it.text }
}

data class LabelGuess(
    val producer: String = "",
    val name: String = "",
    val denomination: String = "",
    val region: String = "",
    val country: String = "",
    val color: WineColor? = null,
    /** null se l'etichetta non dice nulla sulle bollicine. */
    val style: WineStyle? = null,
    val vintage: Int? = null,
    val grapes: List<String> = emptyList(),
    /** 0..1: quanto l'etichetta sembra riconosciuta. */
    val confidence: Float = 0f,
    val rawText: String = "",
) {
    val isEmpty: Boolean get() = producer.isBlank() && name.isBlank() && denomination.isBlank()

    /** Campi del primo, completati con quelli del secondo (es. fronte + retro). */
    fun mergedWith(other: LabelGuess): LabelGuess = copy(
        producer = producer.ifBlank { other.producer },
        name = name.ifBlank { other.name.takeIf { n -> Text.normalize(n) != Text.normalize(producer) }.orEmpty() },
        denomination = denomination.ifBlank { other.denomination },
        region = region.ifBlank { other.region },
        country = country.ifBlank { other.country },
        color = color ?: other.color,
        style = style ?: other.style,
        vintage = vintage ?: other.vintage,
        grapes = (grapes + other.grapes).distinctBy { Text.normalize(it) },
        rawText = listOf(rawText, other.rawText).filter { it.isNotBlank() }.joinToString("\n---\n"),
    ).let { it.copy(confidence = LabelParser.confidenceOf(it)) }
}

/**
 * Estrae i dati del vino dal testo OCR di un'etichetta, con euristiche e dizionari.
 * Non dipende da Android: si testa con semplici righe di testo.
 */
class LabelParser(private val dict: WineDictionary, private val currentYear: Int) {

    fun parse(page: OcrPage): LabelGuess {
        val maxHeight = page.lines.maxOfOrNull { it.height }?.takeIf { it > 0f } ?: 1f
        val lines = page.lines
            .filter { it.text.isNotBlank() }
            .map { Line(it.text.trim(), Text.normalize(it.text), it.height / maxHeight, it.field) }
        if (lines.isEmpty()) return LabelGuess()

        val fullNorm = lines.joinToString(" \n ") { it.norm }
        val denomination = findDenomination(lines)
        // Fuori dal dizionario: la riga con DOC/DOCG/IGT… (o quella sopra la dicitura per esteso).
        val marked = if (denomination == null) findMarkedDenomination(lines) else null
        val vintage = findVintage(lines)
        val ruleProducer = producerFromFields(lines, denomination) ?: findProducer(lines, denomination)
        val (producer, knownProducer) = withKnownProducer(lines, ruleProducer)
        val grapes = findGrapes(fullNorm, denomination?.key ?: marked?.let { Text.normalize(it.place) })
        val name = findName(lines, producer, denomination, vintage, exclude = marked?.lines.orEmpty())
        val style = findStyle(fullNorm, denomination?.value)
        val color = findColor(fullNorm, denomination?.value, style, grapes)

        val guess = LabelGuess(
            producer = producer?.let { Text.smartCase(it) }.orEmpty(),
            name = name?.let { Text.smartCase(it) }.orEmpty(),
            denomination = denomination?.let { formatDenomination(it.value) } ?: marked?.text.orEmpty(),
            region = denomination?.value?.region.orEmpty(),
            country = denomination?.value?.country?.ifBlank { null } ?: findCountry(fullNorm),
            color = color,
            style = style,
            vintage = vintage?.year,
            grapes = grapes.map { it.name },
            rawText = page.text,
        )
        val confidence = confidenceOf(guess) + if (knownProducer) KNOWN_PRODUCER_BONUS else 0f
        return guess.copy(confidence = confidence.coerceAtMost(1f))
    }

    private data class Line(val raw: String, val norm: String, val rel: Float, val field: LabelField? = null)
    private data class YearHit(val year: Int, val line: Line)

    // ---------- Annata ----------

    private val yearRegex = Regex("(?<![\\d.,])(19\\d{2}|20\\d{2})(?![\\d.,%])")
    private val foundedWords = listOf("dal ", "since", "fondat", "founded", "est.", "depuis", "seit", "desde", "anno di", "©", "copyright", "dall'anno", "established")
    private val vintageWords = listOf("vendemmia", "vintage", "millesime", "cosecha", "annata", "jahrgang", "harvest", "colheita")

    private val award = Regex("[gc]ambero|bere\\s?bene|bibenda|tre bicchieri|slow wine|decanter|mundus vini|concours|\\bmeda(?:l|gl)|\\baward")

    private fun findVintage(lines: List<Line>): YearHit? {
        var best: YearHit? = null
        var bestScore = Float.NEGATIVE_INFINITY
        for ((i, line) in lines.withIndex()) {
            if (foundedWords.any { it in line.norm }) continue
            // L'anno di un premio (bollino "Gambero Rosso - Berebene 2025") non è l'annata.
            if (listOfNotNull(lines.getOrNull(i - 1), line, lines.getOrNull(i + 1)).any { award.containsMatchIn(it.norm) }) continue
            for (m in yearRegex.findAll(line.norm)) {
                val year = m.value.toInt()
                if (year < 1900 || year > currentYear) continue
                var score = line.rel * 2f
                if (vintageWords.any { it in line.norm }) score += 3f
                if (line.norm.trim() == m.value) score += 1.5f
                if (isNoise(line.norm)) score -= 1f
                if (score > bestScore) { bestScore = score; best = YearHit(year, line) }
            }
        }
        return best
    }

    // ---------- Denominazione ----------

    private val classMarkers = listOf(
        "docg", "d.o.c.g", "doc", "d.o.c", "igt", "i.g.t", "igp", "i.g.p", "dop", "d.o.p", "aoc", "aop",
        "denominazione di origine", "indicazione geografica", "appellation", "controlee", "controllata",
        "denominacion de origen", "qualitatswein", "pradikatswein", "ava", "vino de pago",
    )

    private fun hasMarker(norm: String) = classMarkers.any { Text.findWord(norm, it) >= 0 || (it.contains(' ') && it in norm) }

    private fun findDenomination(lines: List<Line>): Map.Entry<String, Denomination>? {
        var best: Pair<String, Denomination>? = null
        var bestScore = 0f
        for ((i, line) in lines.withIndex()) {
            if (isAddressOrLegal(line.norm)) continue
            val near = listOfNotNull(lines.getOrNull(i - 1), line, lines.getOrNull(i + 1))
            val markerNear = near.any { hasMarker(it.norm) }
            for ((key, d) in dict.denominations) {
                if (Text.findWord(line.norm, key) < 0) continue
                val multiWord = key.contains(' ')
                // Le denominazioni di una parola sola (Toscana, Porto, Roma…) sono spesso nomi di luogo:
                // valgono solo con una dicitura DOC/AOC vicina o se sono la scritta principale.
                if (!multiWord && !markerNear && line.rel < 0.5f) continue
                var score = key.length.toFloat() / 10f + line.rel
                if (markerNear) score += 2f
                if (score > bestScore) { bestScore = score; best = key to d }
                break // la lista è ordinata per lunghezza: la prima trovata nella riga è la più specifica
            }
        }
        return best?.let { java.util.AbstractMap.SimpleEntry(it.first, it.second) }
    }

    private class MarkedDenomination(val place: String, val cls: String, val lines: Set<Line>) {
        val text: String get() = "$place $cls"
    }

    /** Classe della dicitura, dalla più specifica. */
    private val classPatterns = listOf(
        "DOCG" to Regex("\\bd\\.?\\s?o\\.?\\s?c\\.?\\s?g\\b\\.?|controllata e garantita"),
        "DOCa" to Regex("\\bdoca\\b|denominacion de origen calificada"),
        "DOC" to Regex("\\bd\\.?\\s?o\\.?\\s?c\\b\\.?|origine controllata"),
        "IGT" to Regex("\\bi\\.?\\s?g\\.?\\s?t\\b\\.?|geografica tipica"),
        "IGP" to Regex("\\bi\\.?\\s?g\\.?\\s?p\\b\\.?|geografica protetta|indication geographique protegee"),
        "DOP" to Regex("\\bd\\.?\\s?o\\.?\\s?p\\b\\.?|origine protetta"),
        "AOP" to Regex("\\ba\\.?\\s?o\\.?\\s?p\\b\\.?|appellation d'origine protegee"),
        "AOC" to Regex("\\ba\\.?\\s?o\\.?\\s?c\\b\\.?|appellation .*controlee|appellation controlee"),
        "DO" to Regex("\\bd\\.?\\s?o\\b\\.?(?!\\s?[cpg])|denominacion de origen"),
    )

    /** Tutto ciò che è dicitura di classe, da togliere per lasciare il nome della zona. */
    private val classWords = Regex(
        "(?i)\\b(?:denominazione di origine(?: controllata| protetta)?(?: e garantita)?|indicazione geografica(?: tipica| protetta)?|" +
            "appellation(?: d'origine)?|contr[oô]l[ée]e|prot[ée]g[ée]e|indication g[ée]ographique prot[ée]g[ée]e|denominaci[oó]n de origen(?: calificada)?|" +
            "d\\.?\\s?o\\.?\\s?c\\.?\\s?g\\.?|d\\.?\\s?o\\.?\\s?c\\.?|i\\.?\\s?g\\.?\\s?t\\.?|i\\.?\\s?g\\.?\\s?p\\.?|" +
            "d\\.?\\s?o\\.?\\s?p\\.?|a\\.?\\s?o\\.?\\s?[cp]\\.?|doca|vino)(?=\\s|$|[.,;:()-])",
    )

    /** "e garantita" rimasto da una dicitura spezzata su due righe o letta male ("E GARANTTA"): non è una zona. */
    private val guaranteed = Regex("(?i)\\be?\\s*garan[\\p{L}]*")

    private fun findMarkedDenomination(lines: List<Line>): MarkedDenomination? {
        for ((i, line) in lines.withIndex()) {
            if (isAddressOrLegal(line.norm)) continue
            val cls = classPatterns.firstOrNull { it.second.containsMatchIn(line.norm) }?.first ?: continue
            val rest = clean(line.raw.replace(classWords, " ").replace(guaranteed, " ").replace(Regex("[()]"), " "))
            if (rest.count(Char::isLetter) >= 3 && rest.length <= 40) {
                return MarkedDenomination(Text.smartCase(rest), cls, setOf(line))
            }
            // Dicitura da sola ("Denominazione di Origine Controllata"): la zona è sulla riga sopra.
            val place = sequenceOf(lines.getOrNull(i - 1), lines.getOrNull(i + 1)).filterNotNull().firstOrNull { l ->
                !isNoise(l.norm) && !hasMarker(l.norm) && !guaranteed.containsMatchIn(l.norm) && yearRegex.find(l.norm) == null &&
                    l.norm.count(Char::isLetter) >= 3 && l.norm.length <= 40 && !producerPrefix.containsMatchIn(l.norm)
            } ?: continue
            return MarkedDenomination(Text.smartCase(clean(place.raw)), cls, setOf(line, place))
        }
        return null
    }

    private fun formatDenomination(d: Denomination): String =
        if (d.`class`.isNotBlank() && d.`class` !in setOf("AVA") && !d.name.endsWith(d.`class`)) "${d.name} ${d.`class`}" else d.name

    // ---------- Produttore ----------

    private val producerKeywords = listOf(
        "tenuta", "tenute", "cantina", "cantine", "castello", "fattoria", "podere", "poderi", "cascina", "villa",
        "marchesi", "marchese", "conti", "conte", "principe", "baroni", "barone", "agricola", "vigneti", "vignaioli",
        "chateau", "domaine", "clos", "maison", "mas", "bodega", "bodegas", "quinta", "weingut", "schloss",
        "winery", "estate", "estates", "vineyards", "cellars", "wines", "famiglia", "fratelli", "f.lli",
        "azienda", "agraria", "az", "coop", "cooperativa", "consorzio", "viticoltori", "produttori", "societa",
    )

    /**
     * Righe che iniziano con una forma societaria: sono il produttore anche se scritte in piccolo
     * (es. "Az. Agr. Rossi", "Azienda Agraria Bianchi", "Coop. Valli Unite", "Cantina Sociale di ...").
     */
    private val producerPrefix = Regex(
        "^(?:azienda (?:agricola|agraria|vitivinicola)|az\\.? ?agr(?:icola|aria)?\\.?|az\\.|coop(?:erativa)?\\.?|" +
            "soc(?:ieta)?\\.? ?(?:agr(?:icola)?|coop(?:erativa)?)\\.?|cantina sociale|cantine sociali|consorzio|" +
            "produttori|viticoltori|vignaioli|fattoria|tenuta|podere|cascina)\\b",
    )
    private val bottledBy = Regex(
        "(?:imbottigliat[oa](?: all'origine)?(?: in zona di produzione)?|prodott[oa] e imbottigliat[oa]|bottled|estate bottled|" +
            "mis en bouteille(?: au chateau| au domaine| a la propriete)?|embotellado|abgefullt|engarrafado)" +
            "\\s*(?:da(?:ll[a'o]?|l)?|by|par|por|von|durch|pela|pelo)?\\s+(.+)",
    )
    private val legalNoise = Regex(
        "\\b(?:az(?:ienda)?\\.? ?agr(?:icola)?\\.?|soc(?:iet[aà])?\\.? ?agr(?:icola)?\\.?|societ[aà] agricola|s\\.?r\\.?l\\.?|s\\.?p\\.?a\\.?|" +
            "s\\.s\\.?|s\\.?a\\.?s\\.?|s\\.?n\\.?c\\.?|gmbh|ltd|inc)(?=\\s|$|[,.])\\.?",
        RegexOption.IGNORE_CASE,
    )

    private fun findProducer(lines: List<Line>, denomination: Map.Entry<String, Denomination>?): String? {
        lines.firstOrNull { l -> !isNoise(l.norm) && l.norm.length <= 60 && producerPrefix.containsMatchIn(l.norm) }
            ?.let { return clean(it.raw) }
        val keywordLine = lines
            .filter { l -> !isNoise(l.norm) && producerKeywords.any { Text.findWord(l.norm, it) >= 0 } }
            .filter { l -> l.norm.length <= 45 }
            .maxByOrNull { it.rel }
        if (keywordLine != null && keywordLine.rel >= 0.2f) return withContinuation(lines, keywordLine, denomination)

        for (l in lines) {
            val m = bottledBy.find(l.norm) ?: continue
            val start = m.groups[1]!!.range.first
            // Recupera il testo originale (con maiuscole) dalla stessa posizione circa.
            val original = l.raw.substring(minOf(start, l.raw.length))
            val who = original.split(Regex(" - |, | – |\\(| via | Via | VIA |;")).first()
            val cleaned = clean(who.replace(legalNoise, " ").replace(Regex("^(?i)(dall'|dalla |dal |da |by |par |por |von )"), ""))
            if (cleaned.length >= 3 && denomination?.key != Text.normalize(cleaned)) return cleaned
        }
        return keywordLine?.let { withContinuation(lines, it, denomination) }
    }

    /**
     * Il produttore dalle righe che il detector dei campi ha segnato come tale: la più grande, con quella
     * subito sopra se segnata anche lei (es. "CHATEAU" sopra "FLEUR CARDINALE"). Solo se sono scritte
     * abbastanza in grande e non sono rumore, annata, tipo di vino, denominazione o regione, che il modello
     * a volte confonde (a meno che contengano un produttore noto).
     */
    private fun producerFromFields(lines: List<Line>, denomination: Map.Entry<String, Denomination>?): String? {
        val tagged = lines.withIndex().filter { (_, l) ->
            l.field == LabelField.PRODUCER && l.rel >= MIN_FIELD_REL && !isNoise(l.norm) && !hasMarker(l.norm) &&
                !looksGarbled(clean(l.raw)) &&
                l.norm.any(Char::isLetter) && yearRegex.find(l.norm) == null && !isTypeWordOnly(l.norm) &&
                (denomination == null || l.norm != denomination.key) &&
                (dict.matchProducer(l.norm) != null || !dict.mentionsPlace(l.norm))
        }
        if (tagged.isEmpty()) return null
        val first = tagged.maxBy { it.value.rel }
        // Solo la riga sopra ("CHATEAU" sopra "FLEUR CARDINALE"): sotto c'è di solito la zona ("VALLE D'AOSTA").
        val next = tagged.firstOrNull { it.index == first.index - 1 }
        val parts = listOfNotNull(first, next).sortedBy { it.index }.map { Text.smartCase(clean(it.value.raw)) }
        return parts.joinToString(" ").takeIf { it.length >= 2 }
    }

    private val oddChars = Regex("[^\\p{L}\\s'’.&-]")
    private val mixedCase = Regex("\\p{Ll}\\p{Lu}")

    /** Lettura OCR rovinata: simboli strani ("(AsTELAR") o minuscola seguita da maiuscola dentro una parola. */
    private fun looksGarbled(raw: String): Boolean = oddChars.containsMatchIn(raw) || mixedCase.containsMatchIn(raw)

    /**
     * Confronta il produttore trovato con le regole ([rule]) con quelli noti del dizionario.
     * - nessun produttore dalle regole: vale quello noto scritto più in grande sull'etichetta;
     * - le regole ne hanno trovato uno che contiene un nome noto: resta il loro, ma è confermato;
     * - quello delle regole somiglia molto a un nome noto (OCR o AI hanno sbagliato lettere): si prende la grafia nota.
     * Un nome noto trovato altrove non sostituisce quello delle regole: nei dati il "marchio" è a volte il nome del vino.
     * Restituisce il produttore e se è fra quelli noti.
     */
    private fun withKnownProducer(lines: List<Line>, rule: String?): Pair<String?, Boolean> {
        if (rule == null) {
            val hit = lines.sortedByDescending { it.rel }.firstNotNullOfOrNull { l ->
                dict.matchProducer(l.norm)?.takeIf { isProducerLine(it, l) }
            }
            return (hit?.name) to (hit != null)
        }
        val ruleNorm = Text.normalize(rule)
        dict.matchProducer(ruleNorm)?.let { known ->
            // La regola ha preso una frase intera ("prodotto da Tenuta X in Toscana"): basta il nome noto.
            val knownWords = WineDictionary.producerKey(known.name).split(' ')
            val extra = WineDictionary.producerKey(rule).split(' ').count { it !in knownWords }
            return (if (knownWords.size > 1 && extra >= SENTENCE_EXTRA_WORDS) known.name else rule) to true
        }
        dict.closestProducer(rule)?.let { return it.name to true }
        return rule to false
    }

    /**
     * Un nome di più parole ("Bartolo Mascarello") vale ovunque sia scritto; uno di una parola sola ("Gaja", "Masi")
     * solo se è quasi tutta la riga: dentro una frase è facile che sia una parola qualunque.
     */
    private fun isProducerLine(p: Producer, line: Line): Boolean {
        val key = WineDictionary.producerKey(p.name)
        if (key.contains(' ')) return true
        val letters = line.norm.count { it.isLetter() }
        return letters > 0 && key.count { it.isLetter() } >= SINGLE_WORD_SHARE * letters
    }

    private val producerArticles = setOf("de", "du", "des", "la", "le", "les", "l", "d", "di", "del", "della", "dei", "degli", "delle", "da", "do", "dos")

    /**
     * Sulle etichette francesi "Château" o "Domaine de la" stanno spesso da soli su una riga e il nome
     * della tenuta sulla riga dopo: in quel caso il produttore è l'unione delle due.
     */
    private fun isKeywordOnly(line: Line): Boolean {
        val words = line.norm.split(' ', '\'').filter { it.isNotBlank() }
        return words.isNotEmpty() && words.all { it in producerKeywords || it in producerArticles } &&
            words.any { it in producerKeywords }
    }

    private fun withContinuation(lines: List<Line>, line: Line, denomination: Map.Entry<String, Denomination>?): String {
        val i = lines.indexOf(line)
        if (!isKeywordOnly(line)) {
            // "DOMAINE DE LA" sopra, "ROMANÉE-CONTI" qui: si antepone.
            val before = lines.getOrNull(i - 1)?.takeIf(::isKeywordOnly) ?: return clean(line.raw)
            return clean(Text.smartCase(clean(before.raw)) + " " + Text.smartCase(clean(line.raw)))
        }
        val next = sequenceOf(lines.getOrNull(i + 1), lines.getOrNull(i - 1)).filterNotNull().firstOrNull { l ->
            !isNoise(l.norm) && !hasMarker(l.norm) && l.norm.any(Char::isLetter) && yearRegex.find(l.norm) == null &&
                (denomination == null || l.norm != denomination.key) && !isTypeWordOnly(l.norm) && l.norm.length <= 40
        } ?: return clean(line.raw)
        val (first, second) = if (lines.indexOf(next) > i) line to next else next to line
        return clean(Text.smartCase(clean(first.raw)) + " " + Text.smartCase(clean(second.raw)))
    }

    // ---------- Nome ----------

    private fun findName(
        lines: List<Line>,
        producer: String?,
        denomination: Map.Entry<String, Denomination>?,
        vintage: YearHit?,
        exclude: Set<Line> = emptySet(),
    ): String? {
        val producerNorm = producer?.let { Text.normalize(it) }
        val candidates = lines.filter { l ->
            l !== vintage?.line && l !in exclude &&
                !isNoise(l.norm) &&
                !hasMarker(l.norm) &&
                l.norm.length in 2..40 &&
                l.norm.any { it.isLetter() } &&
                (producerNorm == null || (l.norm != producerNorm && producerNorm !in l.norm && l.norm !in producerNorm)) &&
                (denomination == null || (l.norm != denomination.key && !l.norm.startsWith(denomination.key + " "))) &&
                !isGrapeList(l.norm) &&
                !isTypeWordOnly(l.norm)
        }
        val best = candidates.maxByOrNull { it.rel } ?: return null
        if (best.rel < 0.3f) return null
        return clean(best.raw)
    }

    private fun isGrapeList(norm: String): Boolean {
        var rest = norm
        var found = 0
        for ((key, _) in dict.grapes) {
            val i = Text.findWord(rest, key)
            if (i >= 0) { found++; rest = rest.removeRange(i, i + key.length) }
        }
        return found >= 2 || (found == 1 && rest.replace(Regex("[^a-z]"), "").length < 3)
    }

    private val typeOnlyWords = setOf(
        "rosso", "bianco", "rosato", "brut", "extra brut", "extra dry", "dry", "sec", "demi-sec", "dosaggio zero", "pas dose",
        "spumante", "red wine", "white wine", "vino rosso", "vino bianco", "riserva", "superiore", "classico", "reserva",
        "gran reserva", "crianza", "vin rouge", "vin blanc", "metodo classico", "methode traditionnelle", "frizzante",
        "grand vin", "grand vin de bordeaux", "vin de bordeaux", "grand vin de bourgogne", "grand cru", "premier cru",
        "1er cru", "cru classe", "grand cru classe", "premier grand cru classe", "cuvee", "vieilles vignes", "vin de france",
        "proprietaire", "proprietaire recoltant", "recoltant", "negociant", "negociant eleveur", "monopole",
    )

    private fun isTypeWordOnly(norm: String) = norm in typeOnlyWords

    // ---------- Vitigni ----------

    private fun findGrapes(fullNorm: String, denominationKey: String?): List<app.chevino.core.recognition.Grape> {
        var text = fullNorm
        // Le parole della denominazione non contano come vitigni (es. "Montepulciano" in Vino Nobile di Montepulciano).
        if (denominationKey != null) text = text.replace(denominationKey, " ")
        val found = mutableListOf<Pair<Int, app.chevino.core.recognition.Grape>>()
        for ((key, g) in dict.grapes) {
            var from = 0
            while (true) {
                val i = Text.findWord(text, key, from)
                if (i < 0) break
                found += i to g
                text = text.replaceRange(i, i + key.length, " ".repeat(key.length))
                from = i + key.length
            }
        }
        return found.sortedBy { it.first }.map { it.second }.distinctBy { it.name }
    }

    // ---------- Colore e tipologia ----------

    private val semiSparkling = listOf("frizzante", "vino frizzante", "petillant", "pet-nat", "pet nat", "col fondo", "perlwein", "aguja")
    private val sparkling = listOf("spumante", "brut", "extra dry", "extra brut", "metodo classico", "metodo martinotti", "methode traditionnelle",
        "methode champenoise", "cremant", "champagne", "prosecco", "cava", "franciacorta", "pas dose", "dosaggio zero", "sekt", "sparkling",
        "mousseux", "espumoso", "espumante")
    private val rose = listOf("rosato", "rose", "rosado", "rosé", "cerasuolo d'abruzzo", "chiaretto", "blush", "kretzer")
    private val red = listOf("rosso", "red", "rouge", "tinto", "rotwein", "vino rosso", "red wine")
    private val white = listOf("bianco", "white", "blanc", "blanco", "weisswein", "branco", "vino bianco", "white wine")

    private fun containsAny(text: String, words: List<String>) = words.any { Text.findWord(text, Text.normalize(it)) >= 0 }

    /** "Frizzante" scritto in etichetta vince su "Prosecco" (che di solito è spumante). */
    private fun findStyle(fullNorm: String, d: Denomination?): WineStyle? = when {
        containsAny(fullNorm, semiSparkling) -> WineStyle.FRIZZANTE
        containsAny(fullNorm, sparkling) -> WineStyle.SPUMANTE
        else -> d?.style
    }

    private fun findColor(fullNorm: String, d: Denomination?, style: WineStyle?, grapes: List<Grape>): WineColor? = when {
        // Le bollicine di una denominazione bianca possono essere rosé: lo dice l'etichetta.
        d?.color == WineColor.BIANCO && style?.sparkling == true && containsAny(fullNorm, rose) -> WineColor.ROSATO
        // "Cerasuolo di Vittoria" è un rosso: si controlla la denominazione prima delle parole del rosato.
        d?.color != null -> d.color
        containsAny(fullNorm, rose) -> WineColor.ROSATO
        containsAny(fullNorm, red) -> WineColor.ROSSO
        containsAny(fullNorm, white) -> WineColor.BIANCO
        // Un metodo classico senza altre indicazioni è quasi sempre bianco, anche da uve rosse (blanc de noirs).
        style == WineStyle.SPUMANTE -> WineColor.BIANCO
        grapes.isNotEmpty() -> if (grapes.count { it.color == "R" } >= grapes.count { it.color == "B" }) WineColor.ROSSO else WineColor.BIANCO
        else -> null
    }

    // ---------- Paese ----------

    private val countries = listOf(
        "Italia" to listOf("italia", "italy", "prodotto in italia", "product of italy"),
        "Francia" to listOf("france", "francia", "produit de france", "product of france"),
        "Spagna" to listOf("espana", "spain", "spagna", "product of spain"),
        "Portogallo" to listOf("portugal", "portogallo"),
        "Germania" to listOf("deutschland", "germany", "germania"),
        "Austria" to listOf("osterreich", "austria"),
    )

    private fun findCountry(fullNorm: String): String =
        countries.firstOrNull { (_, words) -> words.any { Text.findWord(fullNorm, it) >= 0 } }?.first.orEmpty()

    // ---------- Rumore ----------

    private val noiseRegex = Regex(
        "\\d+([.,]\\d+)?\\s*%|\\b\\d+\\s*(ml|cl|lt?)\\b|\\b(e|℮)\\s*\\d|www\\.|@|\\.(com|it|fr|es|de|wine)\\b|" +
            "solfiti|sulfites|sulphites|sulfitos|sulfite|allergen|contiene|contains|enthalt|lotto|\\blot\\b|\\bl\\.\\s?\\d|" +
            "\\d{7,}|\\btel\\b|\\bfax\\b|\\bvol\\b|recycl|riciclo|gravidanza|pregnan|servire|serve at|temperatura|" +
            "premier grand cru|grand cru classe|cru bourgeois|appellation|controlee|contrôlée|mis en bouteille|imbottigliat|bottled|prodotto in|product of",
    )

    private fun isNoise(norm: String) = noiseRegex.containsMatchIn(norm) || isAddressOrLegal(norm)

    private val addressRegex = Regex("\\b(via|viale|piazza|loc\\.|localita|frazione|strada|str\\.|rue|route|calle|street|road|cap)\\b|\\b\\d{5}\\b")
    private fun isAddressOrLegal(norm: String) = addressRegex.containsMatchIn(norm)

    private fun clean(s: String) = s.trim().trim('-', '–', ',', '.', ':', ';', '"', '\'', '«', '»').replace(Regex("\\s+"), " ").trim()

    companion object {
        fun confidenceOf(g: LabelGuess): Float {
            var c = 0f
            if (g.producer.isNotBlank()) c += 0.3f
            if (g.name.isNotBlank() || g.denomination.isNotBlank()) c += if (g.denomination.isNotBlank()) 0.3f else 0.2f
            if (g.vintage != null) c += 0.2f
            if (g.color != null) c += 0.1f
            if (g.grapes.isNotEmpty()) c += 0.1f
            return c.coerceAtMost(1f)
        }

        /** Sotto questa soglia conviene il modello AI (se installato) o la conferma manuale. */
        const val LOW_CONFIDENCE = 0.5f

        /** Un produttore riconosciuto nel dizionario rende la lettura più affidabile. */
        const val KNOWN_PRODUCER_BONUS = 0.1f

        /** Quota minima della riga che un produttore di una sola parola deve occupare. */
        private const val SINGLE_WORD_SHARE = 0.6f

        /** Altezza minima (rispetto alla scritta più grande) di una riga segnata dal detector come produttore. */
        private const val MIN_FIELD_REL = 0.25f

        /** Parole in più oltre al nome noto oltre le quali il produttore delle regole è una frase, non un nome. */
        private const val SENTENCE_EXTRA_WORDS = 3
    }
}
