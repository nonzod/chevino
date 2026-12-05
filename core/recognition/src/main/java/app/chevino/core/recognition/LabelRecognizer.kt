package app.chevino.core.recognition

import android.content.Context
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Year
import javax.inject.Inject
import javax.inject.Singleton

data class RecognitionResult(
    val guess: LabelGuess,
    /** Testo OCR di ogni foto, nello stesso ordine delle foto passate. */
    val ocrTexts: List<String>,
    /** Da quale motore viene il risultato. */
    val source: Source,
) {
    enum class Source { OCR, AI }
}

/**
 * Prova a riconoscere il vino dalle foto: prima OCR + euristiche; se il risultato è povero
 * e c'è un [LabelAiFallback] disponibile, chiede a lui.
 */
@Singleton
class LabelRecognizer @Inject constructor(
    @ApplicationContext private val context: Context,
    private val ocr: OcrEngine,
    private val aiFallback: LabelAiFallback,
) {
    val dictionary: WineDictionary by lazy {
        WineDictionary.fromJson(asset("denominations.json"), asset("grapes.json"))
    }
    private val parser by lazy { LabelParser(dictionary, Year.now().value) }

    private fun asset(name: String) = context.assets.open(name).bufferedReader().use { it.readText() }

    fun parse(page: OcrPage): LabelGuess = parser.parse(page)

    /** true se il modello AI è installato e attivo. */
    fun aiAvailable(): Boolean = aiFallback.isAvailable()

    /**
     * [photos]: la prima è il fronte (etichetta principale), le altre retro/dettagli.
     * [forceAi]: usa il modello AI anche se l'OCR sembra aver funzionato (richiesta esplicita).
     */
    suspend fun recognize(photos: List<Uri>, allowAi: Boolean = true, forceAi: Boolean = false): RecognitionResult = withContext(Dispatchers.Default) {
        val pages = photos.map { runCatching { ocr.read(it) }.getOrDefault(OcrPage(emptyList())) }
        val guess = pages.map(parser::parse).reduceOrNull { acc, g -> acc.mergedWith(g) } ?: LabelGuess()
        val texts = pages.map { it.text }

        val weak = guess.confidence < LabelParser.LOW_CONFIDENCE
        if (allowAi && (weak || forceAi) && photos.isNotEmpty() && aiFallback.isAvailable()) {
            val ai = try {
                aiFallback.recognize(photos.first(), texts.firstOrNull().orEmpty())?.let(::normalizeAi)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
            if (ai != null && !ai.isEmpty) {
                // L'AI vince sui campi che trova; l'OCR completa quelli mancanti.
                return@withContext RecognitionResult(ai.mergedWith(guess), texts, RecognitionResult.Source.AI)
            }
        }
        RecognitionResult(guess, texts, RecognitionResult.Source.OCR)
    }

    /** Allinea la risposta del modello al dizionario: denominazione ufficiale, regione, paese, tipo. */
    internal fun normalizeAi(ai: LabelGuess): LabelGuess {
        val fromDict = if (ai.denomination.isBlank()) LabelGuess()
        else parser.parse(OcrPage(listOf(OcrLine(ai.denomination, 1f))))
        val denomination = fromDict.denomination.ifBlank { ai.denomination.takeUnless { GENERIC_DENOMINATION.matches(it.trim()) }.orEmpty() }
        val known = dictionary.grapes.map { it.second.name }
        return ai.copy(
            producer = Text.smartCase(ai.producer),
            name = Text.smartCase(ai.name),
            denomination = denomination,
            region = ai.region.ifBlank { fromDict.region },
            country = ai.country.ifBlank { fromDict.country },
            type = ai.type ?: fromDict.type,
            grapes = ai.grapes.map { g -> known.firstOrNull { Text.normalize(it) == Text.normalize(g) } ?: Text.smartCase(g) },
            confidence = maxOf(ai.confidence, 0.7f),
        )
    }

    private companion object {
        /** Solo la classe, senza nome: "Denominazione di Origine Controllata", "AOC"… */
        val GENERIC_DENOMINATION = Regex(
            "(?i)(denominazione di origine (controllata|protetta)( e garantita)?|indicazione geografica tipica|" +
                "appellation( d'origine)? contr[oô]l[ée]e|d\\.?o\\.?c\\.?g?\\.?|i\\.?g\\.?t\\.?|a\\.?o\\.?c\\.?|vin de france|vino)",
        )
    }
}

/** Riconoscimento con un modello AI locale (milestone 7). */
interface LabelAiFallback {
    fun isAvailable(): Boolean
    suspend fun recognize(photo: Uri, ocrText: String): LabelGuess?
}
