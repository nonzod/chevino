package app.chevino.ui.wine

import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import app.chevino.core.domain.PhotoRepository
import app.chevino.core.domain.WineRepository
import app.chevino.core.domain.usecase.SaveWine
import app.chevino.core.model.Grapes
import app.chevino.core.model.Photo
import app.chevino.core.model.PhotoKind
import app.chevino.core.model.Vintage
import app.chevino.core.model.VintageId
import app.chevino.core.model.WineDraft
import app.chevino.core.model.WineError
import app.chevino.core.model.WineId
import app.chevino.core.model.fold
import app.chevino.core.recognition.LabelGuess
import app.chevino.core.recognition.RecognitionResult
import app.chevino.core.recognition.WineLabelReader
import app.chevino.navigation.WineEditRoute
import app.chevino.ui.common.EventQueue
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Il campo anno di un'annata esistente: [text] vuoto = senza annata. */
data class VintageYearField(val id: VintageId, val original: Int?, val text: String) {
    val valid: Boolean get() = Vintage.isValidInput(text)
    val year: Int? get() = text.toIntOrNull()
    val changed: Boolean get() = year != original
}

/** Rilettura dell'etichetta dalle foto già salvate del vino. */
sealed interface Reread {
    /** Il vino non ha foto da rileggere. */
    data object NoPhotos : Reread

    /** Ci sono foto ma il modello AI non è installato (si può comunque rileggere col solo testo). */
    data class Ready(val aiAvailable: Boolean) : Reread

    data class Running(val ai: Boolean) : Reread

    /** Lettura applicata ai campi; [undo] riporta i valori di prima. */
    data class Done(val changedFields: Int, val ai: Boolean, val undo: Snapshot) : Reread

    data object Failed : Reread
}

/** Valori del modulo prima di una rilettura. */
data class Snapshot(val draft: WineDraft, val vintages: List<VintageYearField>)

data class WineEditUiState(
    val isNew: Boolean,
    val loaded: Boolean = false,
    val draft: WineDraft = WineDraft(),
    /** Solo per un vino nuovo: anno della prima annata (vuoto = nessuna). */
    val firstYear: String = "",
    /** Solo per un vino esistente: le sue annate, con l'anno modificabile. */
    val vintages: List<VintageYearField> = emptyList(),
    val reread: Reread = Reread.NoPhotos,
    val saving: Boolean = false,
    val showErrors: Boolean = false,
    /** Anno già usato da un'altra annata dello stesso vino (dal salvataggio). */
    val duplicateYear: Int? = null,
    val duplicateNv: Boolean = false,
) {
    val yearValid: Boolean get() = Vintage.isValidInput(firstYear)

    /** Due annate con lo stesso anno nel modulo. */
    val repeatedYears: Set<Int?>
        get() = vintages.filter { it.valid }.groupBy { it.year }.filterValues { it.size > 1 }.keys

    val vintagesValid: Boolean get() = vintages.all { it.valid } && repeatedYears.isEmpty()
}

/** Vino salvato: [isNew] = appena creato (si apre la scheda), altrimenti si torna indietro. */
data class WineSaved(val id: WineId, val isNew: Boolean)

@HiltViewModel
class WineEditViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val repo: WineRepository,
    private val photos: PhotoRepository,
    private val reader: WineLabelReader,
    private val saveWine: SaveWine,
) : ViewModel() {
    private val wineId = savedState.toRoute<WineEditRoute>().wineId?.let(::WineId)

    private val _state = MutableStateFlow(WineEditUiState(isNew = wineId == null, loaded = wineId == null))
    val state: StateFlow<WineEditUiState> = _state.asStateFlow()

    private val saved = EventQueue<WineSaved>()
    val savedEvents: Flow<WineSaved> = saved.events

    /** Foto da rileggere: fronte, retro, bottiglia della stessa annata. */
    private var rereadPhotos: List<Photo> = emptyList()
    private var rereadJob: Job? = null

    init {
        if (wineId != null) {
            viewModelScope.launch {
                val wine = repo.getWine(wineId)
                val vintages = repo.observeVintages(wineId).first().map { VintageYearField(it.id, it.year, it.year?.toString().orEmpty()) }
                rereadPhotos = pickPhotos(photos.observeForWine(wineId).first())
                _state.update {
                    it.copy(
                        loaded = true,
                        draft = wine?.let(WineDraft::of) ?: WineDraft(),
                        vintages = vintages,
                        reread = if (rereadPhotos.isEmpty()) Reread.NoPhotos else Reread.Ready(aiAvailable = false),
                    )
                }
                if (rereadPhotos.isNotEmpty()) {
                    val ai = reader.aiAvailable()
                    _state.update { s -> if (s.reread is Reread.Ready) s.copy(reread = Reread.Ready(ai)) else s }
                }
            }
        }
    }

    fun update(transform: (WineDraft) -> WineDraft) = _state.update { it.copy(draft = transform(it.draft)) }

    fun onYearChange(value: String) = _state.update { it.copy(firstYear = value.digits()) }

    fun onVintageYearChange(id: VintageId, value: String) = _state.update { s ->
        s.copy(
            vintages = s.vintages.map { if (it.id == id) it.copy(text = value.digits()) else it },
            duplicateYear = null,
            duplicateNv = false,
        )
    }

    /** Rilegge le foto del vino (con l'AI se installata) e mette nei campi ciò che trova. */
    fun reread() {
        val current = _state.value.reread
        if (rereadPhotos.isEmpty() || current is Reread.NoPhotos || current is Reread.Running) return
        _state.update { it.copy(reread = Reread.Running(ai = (current as? Reread.Ready)?.aiAvailable ?: false)) }
        rereadJob = viewModelScope.launch {
            val uris = rereadPhotos.mapNotNull { p -> photos.file(p.id)?.let(Uri::fromFile) }
            if (uris.isEmpty()) {
                _state.update { it.copy(reread = Reread.Failed) }
                return@launch
            }
            val ai = reader.aiAvailable()
            _state.update { it.copy(reread = Reread.Running(ai)) }
            val result = reader.recognize(uris, allowAi = ai, forceAi = ai)
            val guess = result.guess
            if (guess.isEmpty && guess.vintage == null) {
                _state.update { it.copy(reread = Reread.Failed) }
                return@launch
            }
            // Solo una lettura dell'AI sostituisce i campi già compilati; quella col solo testo
            // sbaglia spesso sulle etichette decorative e quindi riempie soltanto i campi vuoti.
            val fromAi = result.source == RecognitionResult.Source.AI
            _state.update { s ->
                val before = Snapshot(s.draft, s.vintages)
                val draft = if (fromAi) s.draft.withGuess(guess) else s.draft.fillBlanks(guess)
                val vintages = s.vintages.withYear(guess.vintage, rereadPhotos.firstOrNull()?.vintageId)
                val changed = draft.changedFields(s.draft) + vintages.zip(s.vintages).count { (a, b) -> a.text != b.text }
                s.copy(
                    draft = draft,
                    vintages = vintages,
                    reread = Reread.Done(changed, ai = fromAi, undo = before),
                )
            }
        }
    }

    fun cancelReread() {
        rereadJob?.cancel()
        _state.update { s -> if (s.reread is Reread.Running) s.copy(reread = Reread.Ready((s.reread as Reread.Running).ai)) else s }
    }

    fun undoReread() = _state.update { s ->
        val done = s.reread as? Reread.Done ?: return@update s
        s.copy(draft = done.undo.draft, vintages = done.undo.vintages, reread = Reread.Ready(done.ai))
    }

    fun save() {
        val s = _state.value
        if (s.saving || s.reread is Reread.Running) return
        if (!s.draft.isComplete || !s.yearValid || !s.vintagesValid) {
            _state.update { it.copy(showErrors = true) }
            return
        }
        _state.update { it.copy(saving = true) }
        viewModelScope.launch {
            saveWine(
                wineId,
                s.draft,
                firstYear = if (s.isNew) s.firstYear.toIntOrNull() else null,
                years = s.vintages.filter { it.changed }.associate { it.id to it.year },
            ).fold(
                onFailure = { e ->
                    _state.update {
                        it.copy(
                            saving = false,
                            showErrors = true,
                            duplicateYear = (e as? WineError.VintageExists)?.year,
                            duplicateNv = e is WineError.VintageExists && e.year == null,
                        )
                    }
                },
                onSuccess = { id -> saved.send(WineSaved(id, s.isNew)) },
            )
        }
    }

    private companion object {
        fun String.digits() = filter(Char::isDigit).take(4)

        /**
         * Foto da rileggere: quelle dell'annata della prima etichetta frontale (o della prima foto),
         * fronte per prima, al massimo tre come nella scansione.
         */
        fun pickPhotos(all: List<Photo>): List<Photo> {
            val first = all.firstOrNull { it.kind == PhotoKind.ETICHETTA } ?: all.firstOrNull() ?: return emptyList()
            return all.filter { it.vintageId == first.vintageId }
                .sortedBy { it.kind.ordinal }
                .take(3)
        }

        /** I campi letti sostituiscono quelli attuali; ciò che la lettura non trova resta com'è. */
        fun WineDraft.withGuess(g: LabelGuess) = copy(
            producer = g.producer.ifBlank { producer },
            name = g.name.ifBlank { name },
            denomination = g.denomination.ifBlank { denomination },
            region = g.region.ifBlank { region },
            country = g.country.ifBlank { country },
            color = g.color ?: color,
            style = g.style ?: style,
            grapes = if (g.grapes.isEmpty()) grapes else Grapes.join(g.grapes),
        )

        /** Solo i campi vuoti prendono il valore letto. */
        fun WineDraft.fillBlanks(g: LabelGuess) = copy(
            producer = producer.ifBlank { g.producer },
            name = name.ifBlank { g.name },
            denomination = denomination.ifBlank { g.denomination },
            region = region.ifBlank { g.region },
            country = country.ifBlank { g.country },
            color = color ?: g.color,
            style = style ?: g.style,
            grapes = grapes.ifBlank { Grapes.join(g.grapes) },
        )

        fun WineDraft.changedFields(before: WineDraft) = listOf(
            producer != before.producer, name != before.name, denomination != before.denomination,
            region != before.region, country != before.country, color != before.color,
            style != before.style, grapes != before.grapes,
        ).count { it }

        /** L'anno letto va all'annata delle foto (o all'unica annata), se non è già di un'altra. */
        fun List<VintageYearField>.withYear(year: Int?, photoVintage: VintageId?): List<VintageYearField> {
            if (year == null || year !in Vintage.YEARS) return this
            val target = firstOrNull { it.id == photoVintage } ?: singleOrNull() ?: return this
            if (any { it.id != target.id && it.year == year }) return this
            return map { if (it.id == target.id) it.copy(text = year.toString()) else it }
        }
    }
}
