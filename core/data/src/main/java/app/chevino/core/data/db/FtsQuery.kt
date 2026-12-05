package app.chevino.core.data.db

import java.text.Normalizer

/** Trasforma il testo digitato in un'espressione FTS4 sicura con ricerca per prefisso. */
object FtsQuery {
    /** `null` se non resta nessun termine utile. */
    fun from(input: String): String? {
        val tokens = stripAccents(input.lowercase())
            .split(Regex("[^\\p{L}\\p{N}]+"))
            .filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return null
        return tokens.joinToString(" ") { "$it*" }
    }

    /** Espressione che trova i vini con almeno una delle parole (lunghe almeno [minLength]). */
    fun anyOf(input: String, minLength: Int = 3): String? {
        val tokens = tokens(input).filter { it.length >= minLength }.distinct().take(MAX_TOKENS)
        if (tokens.isEmpty()) return null
        return tokens.joinToString(" OR ") { "$it*" }
    }

    fun tokens(input: String): List<String> =
        stripAccents(input.lowercase()).split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }

    private const val MAX_TOKENS = 24

    /** Gli accenti li toglie già il tokenizer unicode61 dall'indice; li togliamo anche dalla query per coerenza. */
    private fun stripAccents(s: String): String =
        Normalizer.normalize(s, Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "")
}
