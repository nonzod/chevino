package app.chevino.ui.backup

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.chevino.core.domain.BackupRepository
import app.chevino.core.model.BackupError
import app.chevino.core.model.BackupResult
import app.chevino.core.model.Outcome
import app.chevino.core.model.RestoreResult
import app.chevino.core.model.fold
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.time.LocalDate
import javax.inject.Inject

sealed interface BackupUiState {
    data object Idle : BackupUiState
    data object Working : BackupUiState
    data class Exported(val result: BackupResult) : BackupUiState
    data class Restored(val result: RestoreResult) : BackupUiState
    data class Error(val error: BackupError) : BackupUiState
}

/**
 * L'operazione gira nello scope dell'app (vedi BackupRepository): uscire dalla schermata non la
 * interrompe, si perde solo il messaggio finale.
 */
@HiltViewModel
class BackupViewModel @Inject constructor(private val repo: BackupRepository) : ViewModel() {
    private val _state = MutableStateFlow<BackupUiState>(BackupUiState.Idle)
    val state: StateFlow<BackupUiState> = _state.asStateFlow()

    fun suggestedName() = "chevino-${LocalDate.now()}.zip"

    fun export(uri: Uri) = run({ repo.export(uri.toString()) }, BackupUiState::Exported)
    fun restore(uri: Uri) = run({ repo.restore(uri.toString()) }, BackupUiState::Restored)

    private fun <T> run(block: suspend () -> Outcome<BackupError, T>, done: (T) -> BackupUiState) {
        if (_state.value == BackupUiState.Working) return
        _state.value = BackupUiState.Working
        viewModelScope.launch {
            _state.value = block().fold(BackupUiState::Error, done)
        }
    }
}
