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

    /** [photos]: la prima è il fronte (etichetta principale), le altre retro/dettagli. */
    suspend fun recognize(photos: List<Uri>, allowAi: Boolean = true): RecognitionResult = withContext(Dispatchers.Default) {
        val pages = photos.map { runCatching { ocr.read(it) }.getOrDefault(OcrPage(emptyList())) }
        val guess = pages.map(parser::parse).reduceOrNull { acc, g -> acc.mergedWith(g) } ?: LabelGuess()
        val texts = pages.map { it.text }

        if (allowAi && guess.confidence < LabelParser.LOW_CONFIDENCE && photos.isNotEmpty() && aiFallback.isAvailable()) {
            val ai = runCatching { aiFallback.recognize(photos.first(), texts.firstOrNull().orEmpty()) }.getOrNull()
            if (ai != null && !ai.isEmpty) {
                // L'AI vince sui campi che trova; l'OCR completa quelli mancanti.
                return@withContext RecognitionResult(ai.mergedWith(guess), texts, RecognitionResult.Source.AI)
            }
        }
        RecognitionResult(guess, texts, RecognitionResult.Source.OCR)
    }
}

/** Riconoscimento con un modello AI locale (milestone 7). */
interface LabelAiFallback {
    fun isAvailable(): Boolean
    suspend fun recognize(photo: Uri, ocrText: String): LabelGuess?
}
