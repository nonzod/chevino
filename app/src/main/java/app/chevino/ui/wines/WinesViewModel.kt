package app.chevino.ui.wines

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.chevino.core.domain.WineRepository
import app.chevino.core.model.WineSummary
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

data class WinesUiState(
    val loading: Boolean = true,
    val wines: List<WineSummary> = emptyList(),
    val searching: Boolean = false,
)

@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
@HiltViewModel
class WinesViewModel @Inject constructor(repo: WineRepository) : ViewModel() {
    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    val state: StateFlow<WinesUiState> = _query
        .debounce { if (it.isEmpty()) 0 else SEARCH_DEBOUNCE_MS }
        .flatMapLatest { q -> repo.observeSummaries(q).map { WinesUiState(false, it, q.isNotBlank()) } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), WinesUiState())

    fun onQueryChange(value: String) {
        _query.value = value
    }

    private companion object {
        const val SEARCH_DEBOUNCE_MS = 200L
    }
}
