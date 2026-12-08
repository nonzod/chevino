package app.chevino.core.data.db

import app.chevino.core.model.TextNorm

/** Trasforma il testo digitato in un'espressione FTS4 sicura con ricerca per prefisso. */
object FtsQuery {
    private const val MAX_TOKENS = 24

    /** Tutte le parole, ciascuna come prefisso; `null` se non resta nessun termine utile. */
    fun from(input: String): String? {
        val tokens = TextNorm.tokens(input)
        if (tokens.isEmpty()) return null
        return tokens.joinToString(" ") { "$it*" }
    }

    /** Espressione che trova i vini con almeno una delle parole (lunghe almeno [minLength]). */
    fun anyOf(input: String, minLength: Int = 3): String? {
        val tokens = TextNorm.tokens(input).filter { it.length >= minLength }.distinct().take(MAX_TOKENS)
        if (tokens.isEmpty()) return null
        return tokens.joinToString(" OR ") { "$it*" }
    }
}
