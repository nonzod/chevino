package app.chevino.ui.stats

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.chevino.core.data.stats.Stats
import app.chevino.core.data.stats.StatsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class StatsUiState(val onlyMine: Boolean = false, val stats: Stats? = null)

@HiltViewModel
class StatsViewModel @Inject constructor(private val repo: StatsRepository) : ViewModel() {
    private val _state = MutableStateFlow(StatsUiState())
    val state: StateFlow<StatsUiState> = _state.asStateFlow()

    init { load() }

    fun setOnlyMine(value: Boolean) {
        _state.update { it.copy(onlyMine = value) }
        load()
    }

    private fun load() = viewModelScope.launch {
        val onlyMine = _state.value.onlyMine
        val stats = repo.compute(onlyMine)
        _state.update { if (it.onlyMine == onlyMine) it.copy(stats = stats) else it }
    }
}
