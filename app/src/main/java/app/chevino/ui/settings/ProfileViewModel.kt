package app.chevino.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.chevino.core.domain.IdentityRepository
import app.chevino.core.domain.usecase.Rename
import app.chevino.core.model.DisplayName
import app.chevino.core.model.onSuccess
import app.chevino.ui.common.EventQueue
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ProfileUiState(
    val userId: String = "",
    val savedName: String = "",
    val name: String = "",
    val saving: Boolean = false,
) {
    val canSave: Boolean
        get() = !saving && DisplayName.normalize(name).let { it.isNotEmpty() && it != savedName }
}

@HiltViewModel
class ProfileViewModel @Inject constructor(
    identity: IdentityRepository,
    private val rename: Rename,
) : ViewModel() {
    private val _state = MutableStateFlow(ProfileUiState())
    val state: StateFlow<ProfileUiState> = _state.asStateFlow()

    private val saved = EventQueue<Unit>()
    val savedEvents: Flow<Unit> = saved.events

    init {
        viewModelScope.launch {
            identity.current()?.let { id ->
                _state.value = ProfileUiState(id.userId, id.displayName, id.displayName)
            }
        }
    }

    fun onNameChange(value: String) {
        _state.update { it.copy(name = value.take(DisplayName.MAX_LENGTH)) }
    }

    fun save() {
        if (!_state.value.canSave) return
        val normalized = DisplayName.normalize(_state.value.name)
        _state.update { it.copy(saving = true) }
        viewModelScope.launch {
            rename(normalized).onSuccess {
                _state.update { it.copy(savedName = normalized, name = normalized) }
                saved.send(Unit)
            }
            _state.update { it.copy(saving = false) }
        }
    }
}
