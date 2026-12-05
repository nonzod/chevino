package app.chevino.ui.scan

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.chevino.core.data.db.WineEntity
import app.chevino.core.data.repo.WineDraft
import app.chevino.core.data.repo.WineRepository
import app.chevino.core.model.PhotoKind
import app.chevino.core.recognition.LabelGuess
import app.chevino.core.recognition.LabelParser
import app.chevino.core.recognition.LabelRecognizer
import app.chevino.core.recognition.RecognitionResult
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject

enum class ScanStep { Capture, Analyzing, Review }

data class ScanUiState(
    val step: ScanStep = ScanStep.Capture,
    val shots: List<Uri> = emptyList(),
    val draft: WineDraft = WineDraft(),
    val year: String = "",
    val ocrTexts: List<String> = emptyList(),
    val confidence: Float = 0f,
    val source: RecognitionResult.Source = RecognitionResult.Source.OCR,
    val matches: List<WineEntity> = emptyList(),
    /** Vino esistente scelto tra i [matches]; null = vino nuovo. */
    val selectedMatchId: String? = null,
    val saving: Boolean = false,
    val showErrors: Boolean = false,
    /** Il modello AI è installato e attivo. */
    val aiAvailable: Boolean = false,
    /** Durante l'analisi: il modello AI potrebbe essere al lavoro (attesa più lunga). */
    val aiMayRun: Boolean = false,
) {
    val lowConfidence: Boolean get() = confidence < LabelParser.LOW_CONFIDENCE
    val yearValid: Boolean
        get() = year.isEmpty() || year.toIntOrNull()?.let { it in WineRepository.MIN_YEAR..WineRepository.MAX_YEAR } == true
    val selectedMatch: WineEntity? get() = matches.firstOrNull { it.id == selectedMatchId }
}

@HiltViewModel
class ScanViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val recognizer: LabelRecognizer,
    private val wines: WineRepository,
) : ViewModel() {
    private val _state = MutableStateFlow(ScanUiState())
    val state: StateFlow<ScanUiState> = _state.asStateFlow()

    /** File temporaneo per il prossimo scatto. */
    fun newShotFile(): File = File(context.cacheDir, "captures").apply { mkdirs() }
        .let { File.createTempFile("scan_", ".jpg", it) }

    fun addShot(uri: Uri) = _state.update { it.copy(shots = (it.shots + uri).take(MAX_SHOTS)) }

    fun removeShot(index: Int) = _state.update { s -> s.copy(shots = s.shots.filterIndexed { i, _ -> i != index }) }

    fun retake() {
        deleteTempShots()
        _state.value = ScanUiState()
    }

    private var analysis: kotlinx.coroutines.Job? = null

    /** [forceAi]: richiesta esplicita di usare il modello AI anche se l'OCR ha trovato qualcosa. */
    fun analyze(forceAi: Boolean = false) {
        val shots = _state.value.shots
        if (shots.isEmpty()) return
        val ai = recognizer.aiAvailable()
        _state.update { it.copy(step = ScanStep.Analyzing, aiAvailable = ai, aiMayRun = ai) }
        analysis = viewModelScope.launch {
            val result = recognizer.recognize(shots, forceAi = forceAi)
            val draft = result.guess.toDraft()
            val matches = wines.findSimilar(draft).map { it.first }
            _state.update {
                it.copy(
                    step = ScanStep.Review,
                    draft = draft,
                    year = result.guess.vintage?.toString().orEmpty(),
                    ocrTexts = result.ocrTexts,
                    confidence = result.guess.confidence,
                    source = result.source,
                    aiMayRun = false,
                    matches = matches,
                    // Somiglianza alta: proponiamo già il vino esistente.
                    selectedMatchId = matches.firstOrNull()?.takeIf { m -> isStrongMatch(m, draft) }?.id,
                )
            }
        }
    }

    /** Interrompe l'analisi (es. il modello AI ci mette troppo) e torna agli scatti. */
    fun cancelAnalysis() {
        analysis?.cancel()
        _state.update { it.copy(step = ScanStep.Capture, aiMayRun = false) }
    }

    private fun isStrongMatch(w: WineEntity, d: WineDraft): Boolean {
        fun n(s: String) = s.lowercase().filter { it.isLetterOrDigit() }
        return n(w.producer) == n(d.producer) && (n(w.name) == n(d.name) || d.name.isBlank())
    }

    fun updateDraft(transform: (WineDraft) -> WineDraft) = _state.update { it.copy(draft = transform(it.draft)) }
    fun onYearChange(v: String) = _state.update { it.copy(year = v.filter(Char::isDigit).take(4)) }
    fun selectMatch(id: String?) = _state.update { it.copy(selectedMatchId = id) }

    fun save(onSaved: (String) -> Unit) {
        val s = _state.value
        if (s.saving) return
        if ((s.selectedMatchId == null && !s.draft.isValid) || !s.yearValid) {
            _state.update { it.copy(showErrors = true) }
            return
        }
        _state.update { it.copy(saving = true) }
        viewModelScope.launch {
            val wineId = s.selectedMatchId ?: wines.saveWine(null, s.draft)
            val vintageId = wines.addVintage(wineId, s.year.toIntOrNull())
            s.shots.forEachIndexed { i, uri ->
                runCatching {
                    wines.addPhoto(
                        wineId, vintageId,
                        if (i == 0) PhotoKind.ETICHETTA else PhotoKind.RETRO,
                        uri, s.ocrTexts.getOrNull(i),
                    )
                }
            }
            deleteTempShots()
            onSaved(wineId)
        }
    }

    private fun deleteTempShots() {
        val captures = File(context.cacheDir, "captures").canonicalPath
        _state.value.shots.forEach { uri ->
            if (uri.scheme == "file") uri.path?.let { File(it) }?.takeIf { it.canonicalPath.startsWith(captures) }?.delete()
        }
    }

    override fun onCleared() {
        if (_state.value.step != ScanStep.Analyzing && !_state.value.saving) deleteTempShots()
    }

    private fun LabelGuess.toDraft() = WineDraft(
        producer = producer,
        name = name,
        denomination = denomination,
        region = region,
        country = country,
        type = type,
        grapes = grapes.joinToString(", "),
    )

    companion object {
        const val MAX_SHOTS = 3
    }
}
