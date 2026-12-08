package app.chevino.ui.onboarding

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.chevino.core.domain.usecase.Register
import app.chevino.core.model.DisplayName
import app.chevino.core.model.fold
import app.chevino.ui.common.EventQueue
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.Flow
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
    val canContinue: Boolean get() = DisplayName.normalize(name).isNotEmpty() && !saving
}

@HiltViewModel
class OnboardingViewModel @Inject constructor(private val register: Register) : ViewModel() {
    private val _state = MutableStateFlow(OnboardingUiState())
    val state: StateFlow<OnboardingUiState> = _state.asStateFlow()

    private val done = EventQueue<Unit>()
    val doneEvents: Flow<Unit> = done.events

    fun onNameChange(value: String) {
        _state.update { it.copy(name = value.take(DisplayName.MAX_LENGTH)) }
    }

    fun submit() {
        if (!_state.value.canContinue) return
        _state.update { it.copy(saving = true) }
        viewModelScope.launch {
            register(_state.value.name).fold(
                onFailure = { _state.update { it.copy(saving = false) } },
                onSuccess = { done.send(Unit) },
            )
        }
    }
}
