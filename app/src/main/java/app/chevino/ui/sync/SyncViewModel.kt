package app.chevino.ui.sync

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.chevino.core.data.sync.DuplicatePair
import app.chevino.core.data.sync.Duplicates
import app.chevino.core.sync.NearbyPeer
import app.chevino.core.sync.NearbySync
import app.chevino.core.sync.SyncState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SyncViewModel @Inject constructor(
    private val sync: NearbySync,
    private val duplicates: Duplicates,
) : ViewModel() {
    val state: StateFlow<SyncState> = sync.state

    private val _duplicates = MutableStateFlow<List<DuplicatePair>>(emptyList())
    val duplicatePairs: StateFlow<List<DuplicatePair>> = _duplicates.asStateFlow()

    init {
        viewModelScope.launch {
            sync.state.collect { if (it is SyncState.Done) refreshDuplicates() }
        }
        viewModelScope.launch { refreshDuplicates() }
    }

    fun start() { sync.start() }
    fun connect(peer: NearbyPeer) { sync.connect(peer) }
    fun accept(endpointId: String) { sync.accept(endpointId) }
    fun reject(endpointId: String) { sync.reject(endpointId) }
    fun again() { sync.searchAgain() }

    fun merge(pair: DuplicatePair) = viewModelScope.launch {
        duplicates.merge(pair)
        refreshDuplicates()
    }

    fun dismiss(pair: DuplicatePair) = _duplicates.update { list -> list.filter { it != pair } }

    private suspend fun refreshDuplicates() {
        _duplicates.value = runCatching { duplicates.find() }.getOrDefault(emptyList())
    }

    override fun onCleared() {
        sync.stop()
    }
}
