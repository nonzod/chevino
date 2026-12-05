package app.chevino.ui.onboarding

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.chevino.R
import app.chevino.core.data.identity.IdentityRepository
import app.chevino.core.data.repo.CellarRepository
import app.chevino.core.data.repo.UserRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class OnboardingUiState(
    val name: String = "",
    val saving: Boolean = false,
) {
    val canContinue: Boolean get() = IdentityRepository.normalizeName(name).isNotEmpty() && !saving
}

@HiltViewModel
class OnboardingViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val identity: IdentityRepository,
    private val users: UserRepository,
    private val cellars: CellarRepository,
) : ViewModel() {
    private val _state = MutableStateFlow(OnboardingUiState())
    val state: StateFlow<OnboardingUiState> = _state.asStateFlow()

    fun onNameChange(value: String) {
        _state.update { it.copy(name = value.take(IdentityRepository.MAX_NAME_LENGTH)) }
    }

    fun submit(onDone: () -> Unit) {
        if (!_state.value.canContinue) return
        _state.update { it.copy(saving = true) }
        viewModelScope.launch {
            identity.register(_state.value.name)
            users.syncSelf()
            cellars.ensureDefaultCellar(context.getString(R.string.cellar_default_name))
            onDone()
        }
    }
}
