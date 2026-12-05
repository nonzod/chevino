package app.chevino.core.data.search

import app.chevino.core.data.db.FtsQuery

/** Dati minimi di un vino per riconoscerlo dalla fotocamera. */
data class IndexedWine(
    val wineId: String,
    val producer: String,
    val name: String,
    val denomination: String,
    /** Testo OCR delle etichette già salvate. */
    val labelText: String,
    val embeddings: List<FloatArray>,
)

data class MatchScore(val wineId: String, val score: Float, val textScore: Float, val imageScore: Float)

/**
 * Confronta quello che inquadra la fotocamera (testo OCR e impronta visiva) con i vini salvati.
 * Puro Kotlin: testabile senza telefono.
 */
class WineMatcher(wines: List<IndexedWine>) {
    private class Entry(val wine: IndexedWine, val core: Set<String>, val denom: Set<String>, val label: Set<String>)

    private val entries = wines.map { w ->
        Entry(
            w,
            core = significant("${w.producer} ${w.name}"),
            denom = significant(w.denomination),
            label = significant(w.labelText),
        )
    }

    val size: Int get() = entries.size

    fun match(ocrText: String?, embedding: FloatArray?, limit: Int = 3): List<MatchScore> {
        val seen = ocrText?.let { significant(it) }.orEmpty()
        return entries.map { e ->
            val text = textScore(e, seen)
            val image = embedding?.let { q -> e.wine.embeddings.maxOfOrNull { Embeddings.cosine(q, it) } }?.let(::imageScore) ?: 0f
            // Il segnale più forte decide; se concordano, il punteggio sale.
            val combined = maxOf(text, image * 0.9f) + 0.2f * minOf(text, image)
            MatchScore(e.wine.wineId, combined.coerceAtMost(1f), text, image)
        }
            .filter { it.score >= MIN_SCORE }
            .sortedByDescending { it.score }
            .take(limit)
    }

    private fun textScore(e: Entry, seen: Set<String>): Float {
        if (seen.isEmpty()) return 0f
        val coreScore = if (e.core.isEmpty()) 0f else e.core.count { it in seen }.toFloat() / e.core.size
        val denomScore = if (e.denom.isEmpty()) 0f else e.denom.count { it in seen }.toFloat() / e.denom.size
        // Parole dell'etichetta salvata ritrovate ora (utile per i vini senza nome chiaro).
        val labelHits = if (e.label.isEmpty()) 0f else minOf(1f, e.label.count { it in seen } / 6f)
        return (coreScore * 0.75f + denomScore * 0.15f + labelHits * 0.25f).coerceAtMost(1f)
    }

    /** Coseno MobileNet: stessa etichetta ~0.8+, etichette diverse ~0.3–0.6. */
    private fun imageScore(cos: Float): Float = ((cos - IMAGE_FLOOR) / (IMAGE_CEIL - IMAGE_FLOOR)).coerceIn(0f, 1f)

    companion object {
        const val MIN_SCORE = 0.45f
        private const val IMAGE_FLOOR = 0.6f
        private const val IMAGE_CEIL = 0.9f

        private val stopWords = setOf(
            "vino", "wine", "vin", "rosso", "bianco", "rosato", "red", "white", "della", "delle", "dello", "degli",
            "del", "dei", "and", "the", "les", "des", "doc", "docg", "igt", "igp", "dop", "aoc", "denominazione",
            "origine", "controllata", "garantita", "indicazione", "geografica", "tipica", "contiene", "solfiti",
            "imbottigliato", "prodotto", "italia", "italy", "vol", "riserva", "superiore", "classico",
        )

        fun significant(text: String): Set<String> =
            FtsQuery.tokens(text).filter { it.length >= 3 && it !in stopWords && !it.all(Char::isDigit) }.toSet()
    }
}
