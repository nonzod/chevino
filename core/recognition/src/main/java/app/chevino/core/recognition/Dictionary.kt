package app.chevino.core.recognition

import app.chevino.core.model.WineColor
import app.chevino.core.model.WineStyle
import app.chevino.core.common.Similarity
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.text.Normalizer

@Serializable
data class Denomination(
    val name: String,
    val region: String = "",
    val country: String = "",
    val color: WineColor? = null,
    /** Solo se la denominazione la stabilisce (es. Franciacorta, Lambrusco, Barolo). */
    val style: WineStyle? = null,
    /** DOCG, DOC, IGT, AOC, DO… (vuoto se sconosciuta). */
    val `class`: String = "",
)

@Serializable
data class Grape(val name: String, val color: String)

/** Produttore noto (da Open Food Facts, licenza ODbL): serve a riconoscerlo e a correggerne la grafia. */
@Serializable
data class Producer(val name: String, val country: String = "")

@Serializable private data class DenominationFile(val version: Int, val denominations: List<Denomination>)
@Serializable private data class GrapeFile(val version: Int, val grapes: List<Grape>)
@Serializable private data class ProducerFile(val version: Int, val producers: List<Producer>)

/** Dizionari per il riconoscimento, con le chiavi già normalizzate. */
class WineDictionary(
    denominations: List<Denomination>,
    grapes: List<Grape>,
    producers: List<Producer> = emptyList(),
) {
    /** Ordinate dalla più lunga, così "Barbera d'Asti" vince su "Asti". */
    val denominations: List<Pair<String, Denomination>> =
        denominations.map { Text.normalize(it.name) to it }.sortedByDescending { it.first.length }

    val grapes: List<Pair<String, Grape>> =
        grapes.map { Text.normalize(it.name) to it }.sortedByDescending { it.first.length }

    /**
     * Produttori per primo parola della chiave normalizzata. Restano fuori le chiavi corte o uguali a una
     * denominazione o a un vitigno ("Barolo", "Nebbiolo"), che sulle etichette vogliono dire altro.
     */
    private val producersByFirstWord: Map<String, List<Pair<String, Producer>>> = run {
        val reserved = (this.denominations.map { it.first } + this.grapes.map { it.first }).toSet()
        producers.asSequence()
            .map { producerKey(it.name) to it }
            .filter { (key, _) -> key.length >= MIN_PRODUCER_KEY && key !in reserved }
            .distinctBy { it.first }
            .groupBy { words(it.first).firstOrNull().orEmpty() }
            .filterKeys { it.isNotEmpty() }
            .mapValues { (_, list) -> list.sortedByDescending { it.first.length } }
    }

    /** Chiave della denominazione più lunga scritta in [text], o null se non ne contiene nessuna. */
    fun denominationKey(text: String): String? {
        val norm = Text.normalize(text)
        return denominations.firstOrNull { (key, _) -> Text.findWord(norm, key) >= 0 }?.first
    }

    val producerCount: Int get() = producersByFirstWord.values.sumOf { it.size }

    /**
     * Il produttore noto più lungo scritto per intero (parole intere) in [norm], testo già normalizzato.
     * null se non ce n'è.
     */
    fun matchProducer(norm: String): Producer? {
        if (producersByFirstWord.isEmpty()) return null
        var best: Pair<String, Producer>? = null
        for (word in words(norm).toSet()) {
            val candidates = producersByFirstWord[word] ?: continue
            val hit = candidates.firstOrNull { Text.findWord(norm, it.first) >= 0 } ?: continue
            if (best == null || hit.first.length > best.first.length) best = hit
        }
        return best?.second
    }

    /**
     * Il produttore noto con la grafia più vicina a [name] (letto male dall'OCR o dall'AI), se lo è abbastanza.
     * Si confrontano solo i produttori con la stessa iniziale, e mai nomi troppo corti per distinguerli.
     * Oltre alla somiglianza, al massimo 1 o 2 lettere diverse: "Poderi Castellare" non è "Podere Ristella".
     */
    fun closestProducer(name: String): Producer? {
        val key = producerKey(name)
        if (key.length < MIN_FUZZY_KEY) return null
        var best: Producer? = null
        var bestScore = FUZZY_THRESHOLD
        for ((first, list) in producersByFirstWord) {
            if (first[0] != key[0]) continue
            for ((k, p) in list) {
                if (k.length < MIN_FUZZY_KEY || kotlin.math.abs(k.length - key.length) > 3) continue
                val score = Similarity.jaroWinkler(key, k)
                if (score >= bestScore && Similarity.levenshtein(key, k) <= maxEdits(key)) { bestScore = score; best = p }
            }
        }
        return best
    }

    /** Regioni delle denominazioni, normalizzate ("valle d'aosta", "bourgogne"...). */
    private val regions: Set<String> = denominations.map { Text.normalize(it.region) }.filter { it.length >= 4 }.toSet()

    /**
     * true se [norm] (testo normalizzato) contiene il nome di una denominazione o di una regione:
     * una riga così è di solito l'origine del vino, non il produttore.
     */
    fun mentionsPlace(norm: String): Boolean =
        regions.any { Text.findWord(norm, it) >= 0 } ||
            this.denominations.any { (key, _) -> key.length >= MIN_PLACE_KEY && Text.findWord(norm, key) >= 0 }

    companion object {
        private val json = Json { ignoreUnknownKeys = true }
        private const val MIN_PLACE_KEY = 6

        /** Lettere diverse ammesse nella correzione: 1 nei nomi brevi, 2 da 8 lettere in su. */
        private fun maxEdits(key: String) = if (key.length >= 8) 2 else 1
        private const val MIN_PRODUCER_KEY = 4
        private const val MIN_FUZZY_KEY = 6
        const val FUZZY_THRESHOLD = 0.92

        private val legalForm = Regex(
            "\\b(?:az(?:ienda)?\\.? ?agr(?:icola|aria)?\\.?|soc(?:ieta)?\\.? ?agr(?:icola)?\\.?|s\\.?r\\.?l\\.?|s\\.?p\\.?a\\.?|" +
                "s\\.?s\\.?|s\\.?a\\.?s\\.?|s\\.?n\\.?c\\.?|gmbh|ltd|inc|sarl|sas|scea|earl|gaec)(?=\\s|$|[,.])\\.?",
        )

        private fun words(norm: String) = norm.split(' ', '\'', '-', ',', '.').filter { it.isNotBlank() }

        /** Chiave di confronto: normalizzata e senza forma societaria ("Az. Agr. Rossi S.r.l." -> "rossi"). */
        fun producerKey(name: String): String =
            Text.normalize(name).replace(legalForm, " ").replace(Regex("\\s+"), " ").trim().trim(',', '.', '-', ' ')

        fun fromJson(denominationsJson: String, grapesJson: String, producersJson: String? = null) = WineDictionary(
            json.decodeFromString<DenominationFile>(denominationsJson).denominations,
            json.decodeFromString<GrapeFile>(grapesJson).grapes,
            producersJson?.let { json.decodeFromString<ProducerFile>(it).producers }.orEmpty(),
        )
    }
}

internal object Text {
    private val marks = Regex("\\p{Mn}+")
    private val apostrophes = Regex("[’‘`´]")
    private val spaces = Regex("\\s+")

    /** Minuscolo, senza accenti, apostrofi uniformi, spazi singoli. */
    fun normalize(s: String): String =
        Normalizer.normalize(s, Normalizer.Form.NFD).replace(marks, "")
            .replace(apostrophes, "'")
            .lowercase()
            .replace(spaces, " ")
            .trim()

    /** Cerca [needle] in [haystack] come parole intere; restituisce l'indice o -1. */
    fun findWord(haystack: String, needle: String, from: Int = 0): Int {
        var i = haystack.indexOf(needle, from)
        while (i >= 0) {
            val before = i == 0 || !haystack[i - 1].isLetterOrDigit()
            val end = i + needle.length
            val after = end >= haystack.length || !haystack[end].isLetterOrDigit()
            if (before && after) return i
            i = haystack.indexOf(needle, i + 1)
        }
        return -1
    }

    private val lowerWords = setOf(
        "di", "del", "della", "dei", "delle", "da", "e", "de", "du", "des", "la", "le", "les", "el", "y", "von", "van", "der",
    )

    /**
     * "BARTOLO MASCARELLO" -> "Bartolo Mascarello", "BARBERA D'ASTI" -> "Barbera d'Asti".
     * Il testo che ha già minuscole resta com'è.
     */
    fun smartCase(s: String): String {
        val trimmed = s.trim()
        if (trimmed.none { it.isLetter() } || trimmed.any { it.isLowerCase() }) return trimmed
        return trimmed.lowercase().split(' ').mapIndexed { i, word ->
            if (i > 0 && word in lowerWords) word else capitalizeParts(word)
        }.joinToString(" ")
    }

    /** Maiuscola all'inizio e dopo - e ', tranne le particelle elise (d', l', dell'…). */
    private fun capitalizeParts(word: String): String {
        val out = StringBuilder()
        var capitalize = true
        for ((i, c) in word.withIndex()) {
            when {
                c == '-' || c == '\'' -> { out.append(c); capitalize = true }
                capitalize && c.isLetter() -> {
                    val elided = word.indexOf('\'', i).let { q -> q in (i + 1)..(i + 4) && word.substring(i, q) in elisions }
                    out.append(if (elided) c else c.titlecaseChar())
                    capitalize = false
                }
                else -> out.append(c)
            }
        }
        return out.toString()
    }

    private val elisions = setOf("d", "l", "dell", "dall", "nell", "all", "sull")
}
