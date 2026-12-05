package app.chevino.ui.aimodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.chevino.core.llm.DeviceCheck
import app.chevino.core.llm.ModelManager
import app.chevino.core.llm.ModelState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

data class AiModelUiState(
    val model: ModelState = ModelState.NotInstalled,
    val enabled: Boolean = true,
    val device: DeviceCheck? = null,
)

@HiltViewModel
class AiModelViewModel @Inject constructor(private val manager: ModelManager) : ViewModel() {
    val state: StateFlow<AiModelUiState> = combine(manager.state, manager.enabled) { model, enabled ->
        AiModelUiState(model, enabled, manager.deviceCheck())
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AiModelUiState(device = manager.deviceCheck()))

    fun download(allowMobileData: Boolean) = manager.download(allowMobileData)
    fun cancel() = manager.cancel()
    fun delete() = manager.delete()
    fun setEnabled(value: Boolean) = manager.setEnabled(value)
}
