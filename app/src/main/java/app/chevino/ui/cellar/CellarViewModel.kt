package app.chevino.ui.cellar

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.chevino.core.data.db.CellarEntity
import app.chevino.core.data.db.StockRow
import app.chevino.core.data.repo.CellarRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

data class CellarUiState(
    val loading: Boolean = true,
    val cellars: List<CellarEntity> = emptyList(),
    /** null = tutte le cantine. */
    val selectedCellarId: String? = null,
    val rows: List<StockRow> = emptyList(),
) {
    val totalBottles: Int get() = rows.sumOf { it.quantity }
    val cellarNames: Map<String, String> get() = cellars.associate { it.id to it.name }
}

@HiltViewModel
class CellarViewModel @Inject constructor(repo: CellarRepository) : ViewModel() {
    private val selected = MutableStateFlow<String?>(null)

    val state: StateFlow<CellarUiState> = combine(repo.observeCellars(), repo.observeStock(), selected) { cellars, stock, sel ->
        // Se la cantina selezionata non esiste più si torna a "tutte".
        val validSel = sel?.takeIf { id -> cellars.any { it.id == id } }
        CellarUiState(
            loading = false,
            cellars = cellars,
            selectedCellarId = validSel,
            rows = if (validSel == null) stock else stock.filter { it.cellarId == validSel },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CellarUiState())

    fun select(cellarId: String?) {
        selected.value = cellarId
    }
}
