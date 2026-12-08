package app.chevino.core.model

import java.text.Normalizer

/** Normalizzazioni del testo condivise da ricerca, riconoscimento, duplicati e form. */
object TextNorm {
    private val MARKS = Regex("\\p{Mn}+")
    private val SPACES = Regex("\\s+")
    private val NON_WORD = Regex("[^\\p{L}\\p{N}]+")
    private val NON_ASCII_WORD = Regex("[^a-z0-9]+")

    /** "Château" → "Chateau". */
    fun stripAccents(s: String): String = Normalizer.normalize(s, Normalizer.Form.NFD).replace(MARKS, "")

    /** Spazi iniziali e finali tolti, spazi interni singoli. */
    fun collapseSpaces(s: String): String = s.trim().replace(SPACES, " ")

    /** Parole in minuscolo, senza accenti (lettere e cifre di qualunque alfabeto). */
    fun tokens(s: String): List<String> = stripAccents(s.lowercase()).split(NON_WORD).filter { it.isNotEmpty() }

    /** Chiave di confronto: minuscolo, senza accenti, solo lettere e cifre ASCII separate da uno spazio. */
    fun key(s: String): String = stripAccents(s).lowercase().replace(NON_ASCII_WORD, " ").trim()

    /** Chiave compatta: come [key] ma senza spazi ("Ca' del Bosco" → "cadelbosco"). */
    fun compactKey(s: String): String = s.lowercase().filter { it.isLetterOrDigit() }
}
