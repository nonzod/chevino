package app.chevino.ui.scan

import android.content.Context
import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.chevino.core.common.ApplicationScope
import app.chevino.core.common.IoDispatcher
import app.chevino.core.common.runCatchingCancellable
import app.chevino.core.domain.PhotoRepository
import app.chevino.core.domain.WineRepository
import app.chevino.core.domain.usecase.SaveScannedWine
import app.chevino.core.domain.usecase.ScanShot
import app.chevino.core.llm.LabelFields
import app.chevino.core.llm.ModelManager
import app.chevino.core.llm.TrainingExamples
import app.chevino.core.model.Grapes
import app.chevino.core.model.ImageSource
import app.chevino.core.model.PhotoId
import app.chevino.core.model.TextNorm
import app.chevino.core.model.Vintage
import app.chevino.core.model.Wine
import app.chevino.core.model.WineColor
import app.chevino.core.model.WineDraft
import app.chevino.core.model.WineId
import app.chevino.core.model.WineStyle
import app.chevino.core.model.fold
import app.chevino.core.recognition.LabelGuess
import app.chevino.core.recognition.LabelParser
import app.chevino.core.recognition.RecognitionResult
import app.chevino.core.recognition.WineLabelReader
import app.chevino.ui.common.EventQueue
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
    /** Righe di testo lette sulle etichette, senza doppioni: si possono spostare nei campi. Calcolate una volta. */
    val recognizedTexts: List<String> = emptyList(),
    val confidence: Float = 0f,
    val source: RecognitionResult.Source = RecognitionResult.Source.OCR,
    val matches: List<Wine> = emptyList(),
    /** Vino esistente scelto tra i [matches]; null = vino nuovo. */
    val selectedMatchId: WineId? = null,
    val saving: Boolean = false,
    val showErrors: Boolean = false,
    /** Il modello AI è installato e attivo. */
    val aiAvailable: Boolean = false,
    val validation: Validation = Validation.Idle,
    /** L'analisi precedente è stata interrotta perché Android ha chiuso l'app: si può riprovare. */
    val interrupted: Boolean = false,
) {
    val lowConfidence: Boolean get() = confidence < LabelParser.LOW_CONFIDENCE
    val yearValid: Boolean get() = Vintage.isValidInput(year)
    val selectedMatch: Wine? get() = matches.firstOrNull { it.id == selectedMatchId }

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

    companion object {
        private const val MAX_TEXTS = 30
        private val TEXT_LENGTH = 2..60

        fun textsFrom(ocrTexts: List<String>): List<String> = ocrTexts.flatMap { it.lines() }
            .map(TextNorm::collapseSpaces)
            .filter { it.length in TEXT_LENGTH && it.any(Char::isLetterOrDigit) }
            .distinctBy { it.lowercase() }
            .take(MAX_TEXTS)
    }
}

/** Azioni della scansione: i passi della schermata ricevono questo, non il ViewModel. */
interface ScanActions {
    fun newShotFile(): File
    fun addShot(uri: Uri)
    fun removeShot(index: Int)
    fun retake()
    fun analyze()
    fun updateDraft(transform: (WineDraft) -> WineDraft)
    fun swapProducerName()
    fun moveText(text: String, target: DraftField)
    fun validateWithAi()
    fun cancelValidation()
    fun toggleChange(field: DraftField)
    fun applyChanges()
    fun dismissChanges()
    fun onYearChange(v: String)
    fun selectMatch(id: WineId?)
}

@HiltViewModel
class ScanViewModel @Inject constructor(
    private val savedState: SavedStateHandle,
    @ApplicationContext private val context: Context,
    private val recognizer: WineLabelReader,
    private val wines: WineRepository,
    private val photos: PhotoRepository,
    private val saveScannedWine: SaveScannedWine,
    private val training: TrainingExamples,
    private val models: ModelManager,
    @IoDispatcher private val io: CoroutineDispatcher,
    @ApplicationScope private val appScope: CoroutineScope,
) : ViewModel(), ScanActions {
    /** Prima lettura automatica (per gli esempi di addestramento) e se l'AI è stata usata. */
    private var firstReading: LabelGuess? = null
    private var firstSource: RecognitionResult.Source = RecognitionResult.Source.OCR
    private var aiUsed = false

    // Se Android ha chiuso l'app durante la scansione, si riparte da dove si era.
    private val _state = MutableStateFlow(ScanSnapshot.decode(savedState[KEY_SNAPSHOT])?.restore() ?: ScanUiState())
    val state: StateFlow<ScanUiState> = _state.asStateFlow()

    init {
        val restored = _state.value
        if (restored.step == ScanStep.Review) {
            viewModelScope.launch {
                val ai = recognizer.aiAvailable()
                val matches = wines.findSimilar(restored.draft).map { it.wine }
                _state.update { it.copy(aiAvailable = ai, matches = matches) }
            }
        }
        viewModelScope.launch {
            _state.map(ScanSnapshot::of).distinctUntilChanged().collect { savedState[KEY_SNAPSHOT] = it.encode() }
        }
    }

    private val savedQueue = EventQueue<WineId>()

    /** Vino salvato: si apre la sua scheda. */
    val saved: Flow<WineId> = savedQueue.events

    /** File temporaneo per il prossimo scatto. */
    override fun newShotFile(): File = File(context.cacheDir, CAPTURES_DIR).apply { mkdirs() }
        .let { File.createTempFile("scan_", ".jpg", it) }

    override fun addShot(uri: Uri) = _state.update { it.copy(shots = (it.shots + uri).take(MAX_SHOTS), interrupted = false) }

    override fun removeShot(index: Int) = _state.update { s -> s.copy(shots = s.shots.filterIndexed { i, _ -> i != index }) }

    override fun retake() {
        validationJob?.cancel()
        deleteTempShots(_state.value.shots)
        _state.value = ScanUiState()
    }

    /** Legge le foto con l'OCR e mostra subito il risultato; poi, se il modello è installato, lo corregge l'AI. */
    override fun analyze() {
        val shots = _state.value.shots
        if (shots.isEmpty() || _state.value.step == ScanStep.Analyzing) return
        validationJob?.cancel()
        _state.update { it.copy(step = ScanStep.Analyzing, interrupted = false) }
        viewModelScope.launch {
            val result = recognizer.recognize(shots, allowAi = false)
            val ai = recognizer.aiAvailable()
            firstReading = result.guess
            firstSource = result.source
            aiUsed = false
            val draft = result.guess.toDraft()
            val matches = wines.findSimilar(draft).map { it.wine }
            _state.update {
                it.copy(
                    step = ScanStep.Review,
                    draft = draft,
                    year = result.guess.vintage?.toString().orEmpty(),
                    ocrTexts = result.ocrTexts,
                    recognizedTexts = ScanUiState.textsFrom(result.ocrTexts),
                    confidence = result.guess.confidence,
                    source = result.source,
                    aiAvailable = ai,
                    validation = if (ai) Validation.Running else Validation.Idle,
                    matches = matches,
                    selectedMatchId = strongMatch(matches, draft),
                )
            }
            if (ai) validationJob = viewModelScope.launch { refineWithAi(shots) }
        }
    }

    /** Rilegge con l'AI e aggiorna i campi, tranne quelli che l'utente ha già corretto a mano nel frattempo. */
    private suspend fun refineWithAi(shots: List<Uri>) {
        val before = _state.value
        val result = recognizer.recognize(shots, allowAi = true)
        if (result.source != RecognitionResult.Source.AI) {
            _state.update { it.copy(validation = Validation.Failed) }
            return
        }
        firstReading = result.guess
        firstSource = result.source
        aiUsed = true
        val read = result.guess.toDraft()
        val year = result.guess.vintage?.toString().orEmpty()
        fun merged(cur: ScanUiState) = cur.draft.updatedFrom(before.draft, read)
        val matches = wines.findSimilar(merged(_state.value)).map { it.wine }
        _state.update { cur ->
            val draft = merged(cur)
            cur.copy(
                draft = draft,
                year = if (cur.year == before.year) year else cur.year,
                confidence = result.guess.confidence,
                source = result.source,
                validation = Validation.Idle,
                matches = matches,
                // Una scelta fatta dall'utente mentre l'AI lavorava non si tocca.
                selectedMatchId = if (cur.selectedMatchId == before.selectedMatchId) strongMatch(matches, draft) else cur.selectedMatchId,
            )
        }
    }

    /** I valori di [read] nei campi rimasti com'erano in [before]; gli altri li ha cambiati l'utente. */
    private fun WineDraft.updatedFrom(before: WineDraft, read: WineDraft): WineDraft {
        fun <T> pick(field: (WineDraft) -> T): T = field(if (field(this) == field(before)) read else this)
        return copy(
            producer = pick { it.producer }, name = pick { it.name }, denomination = pick { it.denomination },
            region = pick { it.region }, country = pick { it.country }, color = pick { it.color }, style = pick { it.style },
            grapes = pick { it.grapes },
        )
    }

    /** Somiglianza alta: proponiamo già il vino esistente. */
    private fun strongMatch(matches: List<Wine>, draft: WineDraft): WineId? =
        matches.firstOrNull()?.takeIf { isStrongMatch(it, draft) }?.id

    private fun isStrongMatch(w: Wine, d: WineDraft): Boolean {
        fun n(s: String) = TextNorm.compactKey(s)
        return n(w.producer) == n(d.producer) && (n(w.name) == n(d.name) || d.name.isBlank())
    }

    override fun updateDraft(transform: (WineDraft) -> WineDraft) = _state.update { it.copy(draft = transform(it.draft)) }

    override fun swapProducerName() = updateDraft { it.copy(producer = it.name, name = it.producer) }

    /**
     * Mette [text] nel campo [target]. Se lo stesso testo era in un altro campo, lì viene tolto
     * (è uno spostamento). Vitigni e note si aggiungono a quanto già scritto.
     */
    override fun moveText(text: String, target: DraftField) = _state.update { s ->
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

    private var validationJob: Job? = null

    /** Fa controllare all'AI i campi attuali sulla foto; le correzioni restano da confermare. */
    override fun validateWithAi() {
        val s = _state.value
        if (s.validation == Validation.Running || s.shots.isEmpty()) return
        _state.update { it.copy(validation = Validation.Running) }
        val proposed = LabelGuess(
            producer = s.draft.producer, name = s.draft.name, denomination = s.draft.denomination,
            region = s.draft.region, country = s.draft.country, color = s.draft.color, style = s.draft.style,
            vintage = s.year.toIntOrNull(), grapes = Grapes.split(s.draft.grapes),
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

    override fun cancelValidation() {
        validationJob?.cancel()
        _state.update { it.copy(validation = Validation.Idle) }
    }

    override fun toggleChange(field: DraftField) = _state.update { s ->
        val v = s.validation as? Validation.Suggestions ?: return@update s
        s.copy(validation = v.copy(changes = v.changes.map { if (it.field == field) it.copy(accepted = !it.accepted) else it }))
    }

    override fun applyChanges() = _state.update { s ->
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

    override fun dismissChanges() = _state.update { it.copy(validation = Validation.Idle) }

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
            DraftField.GRAPES to Grapes.join(g.grapes),
            DraftField.YEAR to g.vintage?.toString().orEmpty(),
        )
        fun norm(v: String) = TextNorm.compactKey(v)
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

    override fun onYearChange(v: String) = _state.update { it.copy(year = v.filter(Char::isDigit).take(4)) }
    override fun selectMatch(id: WineId?) = _state.update { it.copy(selectedMatchId = id) }

    fun save() {
        val s = _state.value
        if (s.saving) return
        if ((s.selectedMatchId == null && !s.draft.isComplete) || !s.yearValid) {
            _state.update { it.copy(showErrors = true) }
            return
        }
        // Si salva ciò che si vede: l'AI ancora al lavoro non deve cambiare i campi durante il salvataggio.
        validationJob?.cancel()
        _state.update { it.copy(saving = true, validation = Validation.Idle) }
        viewModelScope.launch {
            // Vino, annata e foto in un'unica transazione: un errore non lascia vini a metà.
            val shots = s.shots.mapIndexed { i, uri -> ScanShot(ImageSource(uri.toString()), s.ocrTexts.getOrNull(i)) }
            saveScannedWine(s.selectedMatchId, s.draft, s.year.toIntOrNull(), shots).fold(
                onFailure = { _state.update { it.copy(saving = false, showErrors = true) } },
                onSuccess = { saved ->
                    recordExample(s, saved.frontPhotoId)
                    deleteTempShots(s.shots)
                    savedQueue.send(saved.wineId)
                },
            )
        }
    }

    /** Salva foto + lettura automatica + campi confermati, per specializzare in futuro il modello. */
    private suspend fun recordExample(s: ScanUiState, frontPhotoId: PhotoId?) {
        val reading = firstReading ?: return
        val photo = frontPhotoId?.let { photos.file(it) } ?: return
        val match = s.selectedMatch
        val confirmed = if (match != null) {
            LabelFields(match.producer, match.name, match.denomination, match.region, match.country, match.color?.key.orEmpty(), match.style?.key.orEmpty(), s.year.toIntOrNull(),
                match.grapeList)
        } else {
            val d = s.draft.normalized()
            LabelFields(d.producer, d.name, d.denomination, d.region, d.country, d.color?.key.orEmpty(), d.style?.key.orEmpty(), s.year.toIntOrNull(),
                Grapes.split(d.grapes))
        }
        val recognized = LabelFields(reading.producer, reading.name, reading.denomination, reading.region, reading.country,
            reading.color?.key.orEmpty(), reading.style?.key.orEmpty(), reading.vintage, reading.grapes)
        // Gli esempi sono un extra: un errore qui non deve fermare il salvataggio.
        runCatchingCancellable {
            training.record(
                photo = photo,
                ocrText = s.ocrTexts.firstOrNull().orEmpty(),
                source = if (aiUsed) RecognitionResult.Source.AI else firstSource,
                model = if (aiUsed) withContext(io) { models.activeVariant()?.displayName } else null,
                recognized = recognized,
                confirmed = confirmed,
            )
        }
    }

    /** Cancella gli scatti temporanei (solo quelli nella cartella delle catture, mai le foto della galleria). */
    private fun deleteTempShots(shots: List<Uri>) {
        val captures = File(context.cacheDir, CAPTURES_DIR)
        // Lavoro su disco: in un thread di fondo, e senza legarlo alla vita della schermata.
        appScope.launch(io) {
            val root = captures.canonicalPath
            shots.forEach { uri ->
                if (uri.scheme == "file") uri.path?.let(::File)?.takeIf { it.canonicalPath.startsWith(root) }?.delete()
            }
        }
    }

    override fun onCleared() {
        if (_state.value.step != ScanStep.Analyzing && !_state.value.saving) deleteTempShots(_state.value.shots)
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
        grapes = Grapes.join(grapes),
    )

    companion object {
        const val MAX_SHOTS = 3
        private const val CAPTURES_DIR = "captures"
        private const val KEY_SNAPSHOT = "scan"
        private val YEAR = Regex("(?<!\\d)(1[89]\\d{2}|20\\d{2})(?!\\d)")
    }
}
