package app.chevino.ui.aimodel

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.chevino.core.llm.DeviceCheck
import app.chevino.core.llm.ModelManager
import app.chevino.core.llm.TrainingExamples
import app.chevino.core.llm.TrainingStats
import app.chevino.core.llm.VariantStatus
import app.chevino.core.llm.VlmVariant
import app.chevino.core.common.runCatchingCancellable
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class AiModelUiState(
    val variants: List<VariantStatus> = emptyList(),
    val enabled: Boolean = true,
    val device: DeviceCheck? = null,
    val collect: Boolean = true,
    val examples: TrainingStats = TrainingStats(),
    /** Esito dell'ultima esportazione: numero di esempi, -1 = errore. */
    val exported: Int? = null,
)

@HiltViewModel
class AiModelViewModel @Inject constructor(
    private val manager: ModelManager,
    private val training: TrainingExamples,
) : ViewModel() {
    private val exported = MutableStateFlow<Int?>(null)

    val state: StateFlow<AiModelUiState> = combine(
        manager.variants, manager.enabled, training.enabled, training.stats, exported,
    ) { variants, enabled, collect, stats, exp ->
        AiModelUiState(variants, enabled, manager.deviceCheck(), collect, stats, exp)
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AiModelUiState())

    init {
        viewModelScope.launch { training.refresh() }
    }

    fun download(v: VlmVariant, allowMobileData: Boolean) = manager.download(v, allowMobileData)
    fun cancel(v: VlmVariant) = manager.cancel(v)
    fun delete(v: VlmVariant) = manager.delete(v)
    fun use(v: VlmVariant) = manager.setActive(v)
    fun setEnabled(value: Boolean) = manager.setEnabled(value)
    fun setCollect(value: Boolean) = training.setEnabled(value)

    fun export(uri: Uri) = viewModelScope.launch {
        exported.value = runCatchingCancellable { training.export(uri) }.getOrDefault(EXPORT_FAILED)
    }

    fun clearExamples() = viewModelScope.launch { training.clear() }

    companion object {
        const val EXPORT_FAILED = -1
    }
}
