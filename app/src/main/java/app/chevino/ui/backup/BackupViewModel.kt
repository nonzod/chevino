package app.chevino.ui.backup

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.chevino.core.data.backup.BackupRepository
import app.chevino.core.data.backup.BackupResult
import app.chevino.core.data.backup.InvalidBackupException
import app.chevino.core.data.backup.RestoreResult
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
    data class Error(val invalidFile: Boolean) : BackupUiState
}

@HiltViewModel
class BackupViewModel @Inject constructor(private val repo: BackupRepository) : ViewModel() {
    private val _state = MutableStateFlow<BackupUiState>(BackupUiState.Idle)
    val state: StateFlow<BackupUiState> = _state.asStateFlow()

    fun suggestedName() = "chevino-${LocalDate.now()}.zip"

    fun export(uri: Uri) = run { BackupUiState.Exported(repo.export(uri)) }
    fun restore(uri: Uri) = run { BackupUiState.Restored(repo.restore(uri)) }

    private fun run(block: suspend () -> BackupUiState) {
        if (_state.value == BackupUiState.Working) return
        _state.value = BackupUiState.Working
        viewModelScope.launch {
            _state.value = try {
                block()
            } catch (e: InvalidBackupException) {
                BackupUiState.Error(invalidFile = true)
            } catch (e: Exception) {
                BackupUiState.Error(invalidFile = false)
            }
        }
    }
}
