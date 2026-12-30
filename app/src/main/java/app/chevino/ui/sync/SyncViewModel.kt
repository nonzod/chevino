package app.chevino.ui.sync

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.chevino.core.common.runCatchingCancellable
import app.chevino.core.domain.DuplicatesRepository
import app.chevino.core.domain.NearbyPeer
import app.chevino.core.domain.PeerSync
import app.chevino.core.domain.SyncState
import app.chevino.core.model.DuplicatePair
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SyncViewModel @Inject constructor(
    private val sync: PeerSync,
    private val duplicates: DuplicatesRepository,
) : ViewModel() {
    val state: StateFlow<SyncState> = sync.state

    private val _duplicates = MutableStateFlow<List<DuplicatePair>>(emptyList())
    val duplicatePairs: StateFlow<List<DuplicatePair>> = _duplicates.asStateFlow()

    /** Coppie che l'utente ha detto diverse: restano nascoste finché la schermata è aperta. */
    private val dismissed = mutableSetOf<DuplicatePair>()

    init {
        viewModelScope.launch { refreshDuplicates() }
        viewModelScope.launch {
            sync.state.filterIsInstance<SyncState.Done>().collect { refreshDuplicates() }
        }
    }

    fun start() = sync.start()
    fun connect(peer: NearbyPeer) = sync.connect(peer)
    fun accept(endpointId: String) = sync.accept(endpointId)
    fun reject(endpointId: String) = sync.reject(endpointId)
    fun again() = sync.searchAgain()

    fun merge(pair: DuplicatePair) {
        viewModelScope.launch {
            duplicates.merge(pair.keep.id, pair.drop.id)
            refreshDuplicates()
        }
    }

    fun dismiss(pair: DuplicatePair) {
        dismissed += pair
        _duplicates.update { list -> list - pair }
    }

    private suspend fun refreshDuplicates() {
        _duplicates.value = runCatchingCancellable { duplicates.find() }.getOrDefault(emptyList()).filterNot { it in dismissed }
    }

    override fun onCleared() {
        sync.stop()
    }
}
