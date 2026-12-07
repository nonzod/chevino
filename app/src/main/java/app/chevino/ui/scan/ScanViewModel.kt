package app.chevino.ui.scan

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.chevino.core.data.db.WineEntity
import app.chevino.core.data.repo.WineDraft
import app.chevino.core.data.repo.WineRepository
import app.chevino.core.llm.LabelFields
import app.chevino.core.llm.ModelManager
import app.chevino.core.llm.TrainingExamples
import app.chevino.core.model.PhotoKind
import app.chevino.core.model.WineColor
import app.chevino.core.model.WineStyle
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

/** Campi in cui l'utente può spostare un testo letto, e che l'AI può correggere. */
enum class DraftField { PRODUCER, NAME, DENOMINATION, REGION, COUNTRY, COLOR, STYLE, GRAPES, YEAR, NOTES }

/** Correzione proposta dall'AI per un campo; [accepted] = spuntata dall'utente. */
data class FieldChange(val field: DraftField, val old: String, val new: String, val accepted: Boolean = true)

sealed interface Validation {
    data object Idle : Validation
    data object Running : Validation
    data class Suggestions(val changes: List<FieldChange>) : Validation
    data object Confirmed : Validation
    data object Failed : Validation
}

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
    val validation: Validation = Validation.Idle,
) {
    /** Righe di testo lette sulle etichette, senza doppioni: si possono spostare nei campi. */
    val recognizedTexts: List<String>
        get() = ocrTexts.flatMap { it.lines() }
            .map { it.trim().replace(Regex("\\s+"), " ") }
            .filter { it.length in 2..60 && it.any(Char::isLetterOrDigit) }
            .distinctBy { it.lowercase() }
            .take(MAX_TEXTS)

    val lowConfidence: Boolean get() = confidence < LabelParser.LOW_CONFIDENCE
    val yearValid: Boolean
        get() = year.isEmpty() || year.toIntOrNull()?.let { it in WineRepository.MIN_YEAR..WineRepository.MAX_YEAR } == true
    val selectedMatch: WineEntity? get() = matches.firstOrNull { it.id == selectedMatchId }

    fun valueOf(field: DraftField): String = when (field) {
        DraftField.PRODUCER -> draft.producer
        DraftField.NAME -> draft.name
        DraftField.DENOMINATION -> draft.denomination
        DraftField.REGION -> draft.region
        DraftField.COUNTRY -> draft.country
        DraftField.COLOR -> draft.color?.name.orEmpty()
        DraftField.STYLE -> draft.style?.name.orEmpty()
        DraftField.GRAPES -> draft.grapes
        DraftField.YEAR -> year
        DraftField.NOTES -> draft.notes
    }

    private companion object {
        const val MAX_TEXTS = 30
    }
}

@HiltViewModel
class ScanViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val recognizer: LabelRecognizer,
    private val wines: WineRepository,
    private val training: TrainingExamples,
    private val models: ModelManager,
) : ViewModel() {
    /** Prima lettura automatica (per gli esempi di addestramento) e se l'AI è stata usata. */
    private var firstReading: LabelGuess? = null
    private var firstSource: RecognitionResult.Source = RecognitionResult.Source.OCR
    private var aiUsed = false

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
            firstReading = result.guess
            firstSource = result.source
            aiUsed = result.source == RecognitionResult.Source.AI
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
                    validation = Validation.Idle,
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

    fun swapProducerName() = updateDraft { it.copy(producer = it.name, name = it.producer) }

    /**
     * Mette [text] nel campo [target]. Se lo stesso testo era in un altro campo, lì viene tolto
     * (è uno spostamento). Vitigni e note si aggiungono a quanto già scritto.
     */
    fun moveText(text: String, target: DraftField) = _state.update { s ->
        val t = text.trim()
        fun same(v: String) = v.trim().equals(t, ignoreCase = true)
        var d = s.draft
        var year = s.year
        if (target != DraftField.PRODUCER && same(d.producer)) d = d.copy(producer = "")
        if (target != DraftField.NAME && same(d.name)) d = d.copy(name = "")
        if (target != DraftField.DENOMINATION && same(d.denomination)) d = d.copy(denomination = "")
        if (target != DraftField.REGION && same(d.region)) d = d.copy(region = "")
        if (target != DraftField.COUNTRY && same(d.country)) d = d.copy(country = "")
        fun append(old: String) = if (old.isBlank()) t else if (old.contains(t, ignoreCase = true)) old else "$old, $t"
        when (target) {
            DraftField.PRODUCER -> d = d.copy(producer = t)
            DraftField.NAME -> d = d.copy(name = t)
            DraftField.DENOMINATION -> d = d.copy(denomination = t)
            DraftField.REGION -> d = d.copy(region = t)
            DraftField.COUNTRY -> d = d.copy(country = t)
            DraftField.GRAPES -> d = d.copy(grapes = append(d.grapes))
            DraftField.NOTES -> d = d.copy(notes = if (d.notes.isBlank()) t else d.notes + "\n" + t)
            DraftField.YEAR -> YEAR.find(t)?.let { year = it.value }
            DraftField.COLOR, DraftField.STYLE -> Unit
        }
        s.copy(draft = d, year = year)
    }

    private var validationJob: kotlinx.coroutines.Job? = null

    /** Fa controllare all'AI i campi attuali sulla foto; le correzioni restano da confermare. */
    fun validateWithAi() {
        val s = _state.value
        if (s.validation == Validation.Running || s.shots.isEmpty()) return
        _state.update { it.copy(validation = Validation.Running) }
        val proposed = LabelGuess(
            producer = s.draft.producer, name = s.draft.name, denomination = s.draft.denomination,
            region = s.draft.region, country = s.draft.country, color = s.draft.color, style = s.draft.style,
            vintage = s.year.toIntOrNull(), grapes = s.draft.grapes.split(',').map { it.trim() }.filter { it.isNotEmpty() },
        )
        validationJob = viewModelScope.launch {
            val checked = recognizer.validate(s.shots, proposed, s.ocrTexts)
            _state.update { cur ->
                if (checked == null) return@update cur.copy(validation = Validation.Failed)
                val changes = changesFrom(cur, checked)
                cur.copy(validation = if (changes.isEmpty()) Validation.Confirmed else Validation.Suggestions(changes))
            }
        }
    }

    fun cancelValidation() {
        validationJob?.cancel()
        _state.update { it.copy(validation = Validation.Idle) }
    }

    fun toggleChange(field: DraftField) = _state.update { s ->
        val v = s.validation as? Validation.Suggestions ?: return@update s
        s.copy(validation = v.copy(changes = v.changes.map { if (it.field == field) it.copy(accepted = !it.accepted) else it }))
    }

    fun applyChanges() = _state.update { s ->
        val v = s.validation as? Validation.Suggestions ?: return@update s
        aiUsed = true
        var d = s.draft
        var year = s.year
        for (c in v.changes.filter { it.accepted }) when (c.field) {
            DraftField.PRODUCER -> d = d.copy(producer = c.new)
            DraftField.NAME -> d = d.copy(name = c.new)
            DraftField.DENOMINATION -> d = d.copy(denomination = c.new)
            DraftField.REGION -> d = d.copy(region = c.new)
            DraftField.COUNTRY -> d = d.copy(country = c.new)
            DraftField.COLOR -> WineColor.entries.firstOrNull { it.name == c.new }?.let { d = d.copy(color = it) }
            DraftField.STYLE -> WineStyle.entries.firstOrNull { it.name == c.new }?.let { d = d.copy(style = it) }
            DraftField.GRAPES -> d = d.copy(grapes = c.new)
            DraftField.YEAR -> year = c.new
            DraftField.NOTES -> Unit
        }
        s.copy(draft = d, year = year, validation = Validation.Idle)
    }

    fun dismissChanges() = _state.update { it.copy(validation = Validation.Idle) }

    /**
     * Differenze tra i campi attuali e quelli corretti dall'AI. Un campo svuotato conta solo se il suo
     * valore è finito in un altro campo (es. produttore e nome scambiati): l'AI non cancella dati a caso.
     */
    private fun changesFrom(s: ScanUiState, g: LabelGuess): List<FieldChange> {
        val proposed = linkedMapOf(
            DraftField.PRODUCER to g.producer,
            DraftField.NAME to g.name,
            DraftField.DENOMINATION to g.denomination,
            DraftField.REGION to g.region,
            DraftField.COUNTRY to g.country,
            DraftField.COLOR to g.color?.name.orEmpty(),
            DraftField.STYLE to g.style?.name.orEmpty(),
            DraftField.GRAPES to g.grapes.joinToString(", "),
            DraftField.YEAR to g.vintage?.toString().orEmpty(),
        )
        fun norm(v: String) = v.lowercase().filter(Char::isLetterOrDigit)
        val newValues = proposed.values.map(::norm).filter { it.isNotEmpty() }
        return proposed.mapNotNull { (field, new) ->
            val old = s.valueOf(field)
            when {
                norm(old) == norm(new) -> null
                new.isBlank() && newValues.none { it.contains(norm(old)) } -> null
                else -> FieldChange(field, old, new)
            }
        }
    }
    fun onYearChange(v: String) = _state.update { it.copy(year = v.filter(Char::isDigit).take(4)) }
    fun selectMatch(id: String?) = _state.update { it.copy(selectedMatchId = id) }

    fun save(onSaved: (String) -> Unit) {
        val s = _state.value
        if (s.saving) return
        if ((s.selectedMatchId == null && !s.draft.isComplete) || !s.yearValid) {
            _state.update { it.copy(showErrors = true) }
            return
        }
        _state.update { it.copy(saving = true) }
        viewModelScope.launch {
            val wineId = s.selectedMatchId ?: wines.saveWine(null, s.draft)
            val vintageId = wines.addVintage(wineId, s.year.toIntOrNull())
            var frontId: String? = null
            s.shots.forEachIndexed { i, uri ->
                runCatching {
                    wines.addPhoto(
                        wineId, vintageId,
                        if (i == 0) PhotoKind.ETICHETTA else PhotoKind.RETRO,
                        uri, s.ocrTexts.getOrNull(i),
                    )
                }.onSuccess { if (i == 0) frontId = it }
            }
            recordExample(s, frontId)
            deleteTempShots()
            onSaved(wineId)
        }
    }

    /** Salva foto + lettura automatica + campi confermati, per specializzare in futuro il modello. */
    private suspend fun recordExample(s: ScanUiState, frontPhotoId: String?) {
        val reading = firstReading ?: return
        val photo = frontPhotoId?.let { wines.photoFile(it) } ?: return
        val match = s.selectedMatch
        val confirmed = if (match != null) {
            LabelFields(match.producer, match.name, match.denomination, match.region, match.country, match.color?.key.orEmpty(), match.style?.key.orEmpty(), s.year.toIntOrNull(),
                match.grapes.split(',').map { it.trim() }.filter { it.isNotEmpty() })
        } else {
            val d = s.draft.normalized()
            LabelFields(d.producer, d.name, d.denomination, d.region, d.country, d.color?.key.orEmpty(), d.style?.key.orEmpty(), s.year.toIntOrNull(),
                d.grapes.split(',').map { it.trim() }.filter { it.isNotEmpty() })
        }
        val recognized = LabelFields(reading.producer, reading.name, reading.denomination, reading.region, reading.country,
            reading.color?.key.orEmpty(), reading.style?.key.orEmpty(), reading.vintage, reading.grapes)
        runCatching {
            training.record(
                photo = photo,
                ocrText = s.ocrTexts.firstOrNull().orEmpty(),
                source = if (aiUsed) "AI" else firstSource.name,
                model = if (aiUsed) models.activeVariant()?.displayName else null,
                recognized = recognized,
                confirmed = confirmed,
            )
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
        color = color,
        // Se l'etichetta non dice nulla sulle bollicine, il vino si presume fermo.
        style = style ?: WineStyle.FERMO,
        grapes = grapes.joinToString(", "),
    )

    companion object {
        const val MAX_SHOTS = 3
        private val YEAR = Regex("(?<!\\d)(1[89]\\d{2}|20\\d{2})(?!\\d)")
    }
}
