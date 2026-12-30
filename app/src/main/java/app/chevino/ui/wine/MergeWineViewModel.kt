package app.chevino.ui.wine

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import app.chevino.core.domain.DuplicatesRepository
import app.chevino.core.domain.WineRepository
import app.chevino.core.model.Wine
import app.chevino.core.model.WineDraft
import app.chevino.core.model.WineId
import app.chevino.core.model.WineSummary
import app.chevino.label.LabelNotifications
import app.chevino.navigation.MergeWineRoute
import app.chevino.ui.common.EventQueue
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class MergeWineUiState(
    val loading: Boolean = true,
    /** Il vino da cui si è partiti; null se nel frattempo è sparito. */
    val wine: Wine? = null,
    /** I più simili, solo senza ricerca. */
    val similar: List<WineSummary> = emptyList(),
    val others: List<WineSummary> = emptyList(),
)

sealed interface MergeWineEvent {
    data class Merged(val id: WineId) : MergeWineEvent

    /** Uno dei due vini non c'è più. */
    data object Failed : MergeWineEvent
}

/** Scelta del vino da unire a quello aperto. */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class MergeWineViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val wines: WineRepository,
    private val duplicates: DuplicatesRepository,
    private val notifications: LabelNotifications,
) : ViewModel() {
    private val wineId = WineId(savedState.toRoute<MergeWineRoute>().wineId)

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    private val eventQueue = EventQueue<MergeWineEvent>()
    val events: Flow<MergeWineEvent> = eventQueue.events
    private var merging = false

    val state: StateFlow<MergeWineUiState> = combine(
        // Il vino stesso è sempre tra i risultati: si chiede un posto in più.
        wines.observeWine(wineId).map { w -> w to w?.let { wines.findSimilar(WineDraft.of(it), limit = MAX_SIMILAR + 1) }.orEmpty().map { it.wine.id } },
        _query.flatMapLatest { q -> wines.observeSummaries(q).map { q to it } },
    ) { (wine, similarIds), (q, list) ->
        val candidates = list.filter { it.wine.id != wineId }
        val similar = if (q.isBlank()) {
            similarIds.filter { it != wineId }.take(MAX_SIMILAR).mapNotNull { id -> candidates.firstOrNull { it.wine.id == id } }
        } else emptyList()
        MergeWineUiState(false, wine, similar, candidates - similar.toSet())
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MergeWineUiState())

    fun onQueryChange(value: String) {
        _query.value = value
    }

    fun merge(keep: WineId, drop: WineId) {
        if (merging) return
        merging = true
        viewModelScope.launch {
            val kept = duplicates.merge(keep, drop)
            merging = false
            if (kept == null) {
                eventQueue.send(MergeWineEvent.Failed)
            } else {
                // La scheda dell'altro non esiste più: nemmeno la notifica che la apre.
                notifications.cancel(if (kept == keep) drop else keep)
                eventQueue.send(MergeWineEvent.Merged(kept))
            }
        }
    }

    private companion object {
        const val MAX_SIMILAR = 5
    }
}
