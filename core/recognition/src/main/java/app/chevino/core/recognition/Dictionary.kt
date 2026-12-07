package app.chevino.core.recognition

import app.chevino.core.model.WineColor
import app.chevino.core.model.WineStyle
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

@Serializable private data class DenominationFile(val version: Int, val denominations: List<Denomination>)
@Serializable private data class GrapeFile(val version: Int, val grapes: List<Grape>)

/** Dizionari per il riconoscimento, con le chiavi già normalizzate. */
class WineDictionary(
    denominations: List<Denomination>,
    grapes: List<Grape>,
) {
    /** Ordinate dalla più lunga, così "Barbera d'Asti" vince su "Asti". */
    val denominations: List<Pair<String, Denomination>> =
        denominations.map { Text.normalize(it.name) to it }.sortedByDescending { it.first.length }

    val grapes: List<Pair<String, Grape>> =
        grapes.map { Text.normalize(it.name) to it }.sortedByDescending { it.first.length }

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        fun fromJson(denominationsJson: String, grapesJson: String) = WineDictionary(
            json.decodeFromString<DenominationFile>(denominationsJson).denominations,
            json.decodeFromString<GrapeFile>(grapesJson).grapes,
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
