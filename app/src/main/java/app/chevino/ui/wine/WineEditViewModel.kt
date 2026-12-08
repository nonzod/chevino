package app.chevino.ui.wine

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import app.chevino.core.domain.WineRepository
import app.chevino.core.domain.usecase.SaveWine
import app.chevino.core.model.Vintage
import app.chevino.core.model.WineDraft
import app.chevino.core.model.WineId
import app.chevino.core.model.fold
import app.chevino.navigation.WineEditRoute
import app.chevino.ui.common.EventQueue
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class WineEditUiState(
    val isNew: Boolean,
    val loaded: Boolean = false,
    val draft: WineDraft = WineDraft(),
    /** Solo per un vino nuovo: anno della prima annata (vuoto = nessuna). */
    val firstYear: String = "",
    val saving: Boolean = false,
    val showErrors: Boolean = false,
) {
    val yearValid: Boolean get() = Vintage.isValidInput(firstYear)
}

/** Vino salvato: [isNew] = appena creato (si apre la scheda), altrimenti si torna indietro. */
data class WineSaved(val id: WineId, val isNew: Boolean)

@HiltViewModel
class WineEditViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val repo: WineRepository,
    private val saveWine: SaveWine,
) : ViewModel() {
    private val wineId = savedState.toRoute<WineEditRoute>().wineId?.let(::WineId)

    private val _state = MutableStateFlow(WineEditUiState(isNew = wineId == null, loaded = wineId == null))
    val state: StateFlow<WineEditUiState> = _state.asStateFlow()

    private val saved = EventQueue<WineSaved>()
    val savedEvents: Flow<WineSaved> = saved.events

    init {
        if (wineId != null) {
            viewModelScope.launch {
                val wine = repo.getWine(wineId)
                _state.update { it.copy(loaded = true, draft = wine?.let(WineDraft::of) ?: WineDraft()) }
            }
        }
    }

    fun update(transform: (WineDraft) -> WineDraft) = _state.update { it.copy(draft = transform(it.draft)) }

    fun onYearChange(value: String) = _state.update { it.copy(firstYear = value.filter(Char::isDigit).take(4)) }

    fun save() {
        val s = _state.value
        if (s.saving) return
        if (!s.draft.isComplete || !s.yearValid) {
            _state.update { it.copy(showErrors = true) }
            return
        }
        _state.update { it.copy(saving = true) }
        viewModelScope.launch {
            saveWine(wineId, s.draft, firstYear = if (s.isNew) s.firstYear.toIntOrNull() else null).fold(
                onFailure = { _state.update { it.copy(saving = false, showErrors = true) } },
                onSuccess = { id -> saved.send(WineSaved(id, s.isNew)) },
            )
        }
    }
}
