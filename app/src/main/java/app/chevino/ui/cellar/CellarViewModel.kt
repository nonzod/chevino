package app.chevino.ui.cellar

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.chevino.core.domain.CellarRepository
import app.chevino.core.model.Cellar
import app.chevino.core.model.CellarError
import app.chevino.core.model.CellarId
import app.chevino.core.model.CellarLayout
import app.chevino.core.model.Outcome
import app.chevino.core.model.Slot
import app.chevino.core.model.StockItem
import app.chevino.core.model.VintageId
import app.chevino.core.model.onFailure
import app.chevino.ui.common.EventQueue
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class CellarUiState(
    val loading: Boolean = true,
    val cellars: List<Cellar> = emptyList(),
    /** null = tutte le cantine. */
    val selectedCellarId: CellarId? = null,
    val rows: List<StockItem> = emptyList(),
    /** Disposizione della cantina mostrata, se è una sola (selezionata o unica). */
    val layout: CellarLayout? = null,
    /** Vista a griglia dei portabottiglie invece della lista. */
    val grid: Boolean = false,
) {
    val totalBottles: Int = rows.sumOf { it.quantity }
    val cellarNames: Map<CellarId, String> = cellars.associate { it.id to it.name }
    val hasRacks: Boolean get() = layout?.hasRacks == true
    val showGrid: Boolean get() = grid && hasRacks
}

@HiltViewModel
class CellarViewModel @Inject constructor(private val repo: CellarRepository) : ViewModel() {
    private val selected = MutableStateFlow<CellarId?>(null)
    private val grid = MutableStateFlow(true)

    private val slotTakenQueue = EventQueue<Unit>()

    /** Una casella scelta è stata occupata nel frattempo (es. da un sync). */
    val slotTaken: Flow<Unit> = slotTakenQueue.events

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
            layout = shown?.let { layouts[it] ?: CellarLayout.empty(it) },
            grid = g,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CellarUiState())

    fun select(cellarId: CellarId?) {
        selected.value = cellarId
    }

    fun setGrid(on: Boolean) {
        grid.value = on
    }

    fun moveBottle(cellarId: CellarId, vintageId: VintageId, from: Slot, to: Slot?) =
        report { repo.moveBottle(cellarId, vintageId, from, to) }

    fun placeBottle(cellarId: CellarId, vintageId: VintageId, to: Slot) =
        report { repo.placeBottle(cellarId, vintageId, to) }

    private fun report(block: suspend () -> Outcome<CellarError, Unit>) {
        viewModelScope.launch {
            block().onFailure { if (it == CellarError.SlotTaken) slotTakenQueue.send(Unit) }
        }
    }
}
