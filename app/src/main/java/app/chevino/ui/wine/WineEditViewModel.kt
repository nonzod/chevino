package app.chevino.ui.wine

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import app.chevino.core.data.repo.WineDraft
import app.chevino.core.data.repo.WineRepository
import app.chevino.navigation.WineEditRoute
import dagger.hilt.android.lifecycle.HiltViewModel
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
    val yearValid: Boolean
        get() = firstYear.isEmpty() || firstYear.toIntOrNull()?.let { it in WineRepository.MIN_YEAR..WineRepository.MAX_YEAR } == true
}

@HiltViewModel
class WineEditViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val repo: WineRepository,
) : ViewModel() {
    private val wineId = savedState.toRoute<WineEditRoute>().wineId

    private val _state = MutableStateFlow(WineEditUiState(isNew = wineId == null, loaded = wineId == null))
    val state: StateFlow<WineEditUiState> = _state.asStateFlow()

    init {
        if (wineId != null) viewModelScope.launch {
            val wine = repo.getWine(wineId)
            _state.update { it.copy(loaded = true, draft = wine?.let(WineDraft::of) ?: WineDraft()) }
        }
    }

    fun update(transform: (WineDraft) -> WineDraft) = _state.update { it.copy(draft = transform(it.draft)) }

    fun onYearChange(value: String) = _state.update { it.copy(firstYear = value.filter(Char::isDigit).take(4)) }

    /** Al termine chiama [onSaved] con l'id del vino. */
    fun save(onSaved: (String) -> Unit) {
        val s = _state.value
        if (s.saving) return
        if (!s.draft.isComplete || !s.yearValid) {
            _state.update { it.copy(showErrors = true) }
            return
        }
        _state.update { it.copy(saving = true) }
        viewModelScope.launch {
            val id = repo.saveWine(wineId, s.draft)
            if (s.isNew) s.firstYear.toIntOrNull()?.let { repo.addVintage(id, it) }
            onSaved(id)
        }
    }
}
