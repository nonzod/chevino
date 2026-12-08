package app.chevino.ui.scan

import android.net.Uri
import app.chevino.core.model.WineColor
import app.chevino.core.model.WineDraft
import app.chevino.core.model.WineId
import app.chevino.core.model.WineStyle
import app.chevino.core.recognition.RecognitionResult
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

/**
 * Ciò che serve per riprendere una scansione dopo che Android ha chiuso l'app (memoria piena con il
 * modello AI caricato, schermo spento, cambio di app). Salvato come JSON nel SavedStateHandle.
 * Le foto restano nella cache dell'app; qui ci sono solo i loro indirizzi.
 */
@Serializable
internal data class ScanSnapshot(
    val step: String,
    val shots: List<String>,
    val producer: String = "",
    val name: String = "",
    val denomination: String = "",
    val region: String = "",
    val country: String = "",
    val color: String? = null,
    val style: String? = null,
    val grapes: String = "",
    val notes: String = "",
    val year: String = "",
    val ocrTexts: List<String> = emptyList(),
    val confidence: Float = 0f,
    val source: String = RecognitionResult.Source.OCR.name,
    val selectedMatchId: String? = null,
) {
    /**
     * Lo stato da cui ripartire. Un'analisi interrotta torna agli scatti, segnalandolo; le foto
     * sparite dalla cache (pulizia del sistema) si scartano.
     */
    fun restore(): ScanUiState {
        // Gli scatti sono file nella cache (si controlla che ci siano ancora); quelli dalla galleria
        // sono indirizzi content:// e si tengono così.
        val files = shots.map(Uri::parse).filter { u -> u.scheme != "file" || u.path?.let { File(it).exists() } == true }
        val wasStep = ScanStep.entries.firstOrNull { it.name == step } ?: ScanStep.Capture
        val step = when {
            files.isEmpty() -> ScanStep.Capture
            wasStep == ScanStep.Analyzing -> ScanStep.Capture
            else -> wasStep
        }
        return ScanUiState(
            step = step,
            shots = files,
            draft = WineDraft(
                producer, name, denomination, region, country,
                color = WineColor.entries.firstOrNull { it.name == color },
                style = WineStyle.entries.firstOrNull { it.name == style },
                grapes = grapes,
                notes = notes,
            ),
            year = year,
            ocrTexts = ocrTexts,
            recognizedTexts = ScanUiState.textsFrom(ocrTexts),
            confidence = confidence,
            source = RecognitionResult.Source.entries.firstOrNull { it.name == source } ?: RecognitionResult.Source.OCR,
            selectedMatchId = selectedMatchId?.let(::WineId),
            interrupted = wasStep == ScanStep.Analyzing && files.isNotEmpty(),
        )
    }

    fun encode(): String = json.encodeToString(serializer(), this)

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        fun of(s: ScanUiState) = ScanSnapshot(
            step = s.step.name,
            shots = s.shots.map(Uri::toString),
            producer = s.draft.producer,
            name = s.draft.name,
            denomination = s.draft.denomination,
            region = s.draft.region,
            country = s.draft.country,
            color = s.draft.color?.name,
            style = s.draft.style?.name,
            grapes = s.draft.grapes,
            notes = s.draft.notes,
            year = s.year,
            ocrTexts = s.ocrTexts,
            confidence = s.confidence,
            source = s.source.name,
            selectedMatchId = s.selectedMatchId?.value,
        )

        /** null se il testo manca o non si legge (es. salvato da una versione diversa). */
        fun decode(text: String?): ScanSnapshot? = text?.let { runCatching { json.decodeFromString(serializer(), it) }.getOrNull() }
    }
}
