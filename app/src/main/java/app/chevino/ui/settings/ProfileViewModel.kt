package app.chevino.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.chevino.core.data.identity.IdentityRepository
import app.chevino.core.data.repo.UserRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ProfileUiState(
    val userId: String = "",
    val savedName: String = "",
    val name: String = "",
) {
    val canSave: Boolean
        get() = IdentityRepository.normalizeName(name).let { it.isNotEmpty() && it != savedName }
}

@HiltViewModel
class ProfileViewModel @Inject constructor(
    private val identity: IdentityRepository,
    private val users: UserRepository,
) : ViewModel() {
    private val _state = MutableStateFlow(ProfileUiState())
    val state: StateFlow<ProfileUiState> = _state.asStateFlow()

    private val _saved = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val saved: SharedFlow<Unit> = _saved

    init {
        viewModelScope.launch {
            identity.current()?.let { id ->
                _state.value = ProfileUiState(id.userId, id.displayName, id.displayName)
            }
        }
    }

    fun onNameChange(value: String) {
        _state.update { it.copy(name = value.take(IdentityRepository.MAX_NAME_LENGTH)) }
    }

    fun save() {
        if (!_state.value.canSave) return
        viewModelScope.launch {
            identity.rename(_state.value.name)
            users.syncSelf()
            val normalized = IdentityRepository.normalizeName(_state.value.name)
            _state.update { it.copy(savedName = normalized, name = normalized) }
            _saved.tryEmit(Unit)
        }
    }
}
