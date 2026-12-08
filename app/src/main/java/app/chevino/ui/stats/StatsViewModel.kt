package app.chevino.ui.stats

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.chevino.core.domain.StatsRepository
import app.chevino.core.model.Stats
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import java.time.LocalDate
import javax.inject.Inject

/** [stats] null = calcolo in corso per il filtro scelto. */
data class StatsUiState(val onlyMine: Boolean = false, val stats: Stats? = null)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class StatsViewModel @Inject constructor(private val repo: StatsRepository) : ViewModel() {
    private val onlyMine = MutableStateFlow(false)

    /** Cambiare filtro annulla il calcolo precedente: nessun risultato vecchio sovrascrive quello nuovo. */
    val state: StateFlow<StatsUiState> = onlyMine
        .flatMapLatest { mine ->
            flow {
                emit(StatsUiState(mine))
                emit(StatsUiState(mine, repo.compute(mine, LocalDate.now())))
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), StatsUiState())

    fun setOnlyMine(value: Boolean) {
        onlyMine.value = value
    }
}
