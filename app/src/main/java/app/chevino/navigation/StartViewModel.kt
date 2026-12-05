package app.chevino.navigation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.chevino.core.data.identity.IdentityRepository
import app.chevino.core.data.repo.DescriptorRepository
import app.chevino.core.data.repo.UserRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class StartState { Loading, NeedsOnboarding, Ready }

/**
 * Decide la schermata iniziale una sola volta all'avvio: dopo, i cambi di identità
 * (onboarding completato) sono gestiti dalla navigazione, non ricreando il NavHost.
 * Prepara anche i dati di base (descrittori predefiniti, riga utente).
 */
@HiltViewModel
class StartViewModel @Inject constructor(
    identity: IdentityRepository,
    descriptors: DescriptorRepository,
    users: UserRepository,
) : ViewModel() {
    private val _state = MutableStateFlow(StartState.Loading)
    val state: StateFlow<StartState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            descriptors.ensureSeeded()
            val registered = identity.current() != null
            if (registered) users.syncSelf()
            _state.value = if (registered) StartState.Ready else StartState.NeedsOnboarding
        }
    }
}
