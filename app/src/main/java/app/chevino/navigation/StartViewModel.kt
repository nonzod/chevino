package app.chevino.navigation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.chevino.core.common.ApplicationScope
import app.chevino.core.common.runCatchingCancellable
import app.chevino.core.domain.PhotoRepository
import app.chevino.core.domain.usecase.PrepareApp
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class StartState { Loading, NeedsOnboarding, Ready }

/**
 * Decide la schermata iniziale una sola volta all'avvio: dopo, i cambi di identità
 * (onboarding completato) sono gestiti dalla navigazione, non ricreando il NavHost.
 */
@HiltViewModel
class StartViewModel @Inject constructor(
    prepare: PrepareApp,
    photos: PhotoRepository,
    @ApplicationScope appScope: CoroutineScope,
) : ViewModel() {
    private val _state = MutableStateFlow(StartState.Loading)
    val state: StateFlow<StartState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            _state.value = if (prepare()) StartState.Ready else StartState.NeedsOnboarding
        }
        // Impronte visive mancanti (foto vecchie o ricevute col sync): lavoro dell'app, non della schermata.
        appScope.launch { runCatchingCancellable { photos.backfillEmbeddings() } }
    }
}
