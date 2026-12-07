package app.chevino.ui.cellar

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.chevino.core.data.db.CellarEntity
import app.chevino.core.data.db.StockRow
import app.chevino.core.data.repo.CellarLayout
import app.chevino.core.data.repo.CellarRepository
import app.chevino.core.data.repo.Slot
import app.chevino.core.data.repo.SlotTakenException
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class CellarUiState(
    val loading: Boolean = true,
    val cellars: List<CellarEntity> = emptyList(),
    /** null = tutte le cantine. */
    val selectedCellarId: String? = null,
    val rows: List<StockRow> = emptyList(),
    /** Disposizione della cantina mostrata, se è una sola (selezionata o unica). */
    val layout: CellarLayout? = null,
    /** Vista a griglia dei portabottiglie invece della lista. */
    val grid: Boolean = false,
) {
    val totalBottles: Int get() = rows.sumOf { it.quantity }
    val cellarNames: Map<String, String> get() = cellars.associate { it.id to it.name }
    val hasRacks: Boolean get() = layout?.racks?.isNotEmpty() == true
    val showGrid: Boolean get() = grid && hasRacks
}

@HiltViewModel
class CellarViewModel @Inject constructor(private val repo: CellarRepository) : ViewModel() {
    private val selected = MutableStateFlow<String?>(null)
    private val grid = MutableStateFlow(true)

    private val _errors = MutableSharedFlow<Unit>(extraBufferCapacity = 2)
    /** Una casella scelta è stata occupata nel frattempo (es. da un sync). */
    val slotTaken: SharedFlow<Unit> = _errors

    val state: StateFlow<CellarUiState> = combine(
        repo.observeCellars(), repo.observeStock(), repo.observeLayouts(), selected, grid,
    ) { cellars, stock, layouts, sel, g ->
        // Se la cantina selezionata non esiste più si torna a "tutte".
        val validSel = sel?.takeIf { id -> cellars.any { it.id == id } }
        val shown = validSel ?: cellars.singleOrNull()?.id
        CellarUiState(
            loading = false,
            cellars = cellars,
            selectedCellarId = validSel,
            rows = if (validSel == null) stock else stock.filter { it.cellarId == validSel },
            layout = shown?.let { layouts[it] ?: CellarLayout(it, emptyList(), emptyList()) },
            grid = g,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CellarUiState())

    fun select(cellarId: String?) {
        selected.value = cellarId
    }

    fun setGrid(on: Boolean) {
        grid.value = on
    }

    fun moveBottle(cellarId: String, vintageId: String, from: Slot, to: Slot?) = viewModelScope.launch {
        runCatching { repo.moveBottle(cellarId, vintageId, from, to) }.onFailure { if (it is SlotTakenException) _errors.tryEmit(Unit) }
    }

    fun placeBottle(cellarId: String, vintageId: String, to: Slot) = viewModelScope.launch {
        runCatching { repo.placeBottle(cellarId, vintageId, to) }.onFailure { if (it is SlotTakenException) _errors.tryEmit(Unit) }
    }
}
