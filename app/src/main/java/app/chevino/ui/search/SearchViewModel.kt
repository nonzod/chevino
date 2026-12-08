package app.chevino.ui.search

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.chevino.core.common.DefaultDispatcher
import app.chevino.core.common.Images
import app.chevino.core.common.IoDispatcher
import app.chevino.core.common.runCatchingCancellable
import app.chevino.core.domain.SearchHit
import app.chevino.core.domain.SearchRepository
import app.chevino.core.model.WineMatcher
import app.chevino.core.recognition.LabelEmbedder
import app.chevino.core.recognition.OcrEngine
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject

data class SearchUiState(
    val hits: List<SearchHit> = emptyList(),
    /** È stato analizzato almeno un fotogramma con del testo o un'immagine valida. */
    val searched: Boolean = false,
    val paused: Boolean = false,
)

@HiltViewModel
class SearchViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repo: SearchRepository,
    private val ocr: OcrEngine,
    private val embedder: LabelEmbedder,
    @DefaultDispatcher private val compute: CoroutineDispatcher,
    @IoDispatcher private val io: CoroutineDispatcher,
) : ViewModel() {
    private val matcher: StateFlow<WineMatcher?> =
        repo.observeMatcher().stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val _state = MutableStateFlow(SearchUiState())
    val state: StateFlow<SearchUiState> = _state.asStateFlow()

    val indexSize: StateFlow<Int?> = matcher.map { it?.size }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** Un'analisi alla volta: i fotogrammi che arrivano nel frattempo si scartano. */
    private val busy = AtomicBoolean(false)
    @Volatile private var lastRun = 0L

    /** Chiamato dall'analizzatore della fotocamera: decide se il fotogramma va elaborato. */
    fun wantsFrame(): Boolean =
        !_state.value.paused && !busy.get() && System.currentTimeMillis() - lastRun >= FRAME_INTERVAL_MS && matcher.value != null

    /** [bitmap] già ruotata nel verso giusto; viene riciclata qui. */
    fun analyzeFrame(bitmap: Bitmap) {
        if (!busy.compareAndSet(false, true)) {
            bitmap.recycle()
            return
        }
        lastRun = System.currentTimeMillis()
        viewModelScope.launch { analyzeAndRecycle(bitmap) }
    }

    fun analyzeImage(uri: Uri) {
        _state.update { it.copy(paused = true) }
        viewModelScope.launch {
            val bitmap = withContext(io) {
                runCatchingCancellable { Images.decode(MAX_IMAGE_SIDE) { context.contentResolver.openInputStream(uri) } }.getOrNull()
            } ?: return@launch
            // Aspetta che l'eventuale fotogramma in analisi finisca: il risultato della foto scelta vince.
            while (!busy.compareAndSet(false, true)) kotlinx.coroutines.yield()
            analyzeAndRecycle(bitmap)
        }
    }

    fun togglePause() = _state.update { it.copy(paused = !it.paused) }

    private suspend fun analyzeAndRecycle(bitmap: Bitmap) {
        try {
            analyze(bitmap)
        } finally {
            bitmap.recycle()
            busy.set(false)
        }
    }

    private suspend fun analyze(bitmap: Bitmap) = withContext(compute) {
        val m = matcher.value ?: return@withContext
        // OCR e impronta in parallelo; se uno dei due fallisce si cerca con l'altro.
        val (text, embedding) = coroutineScope {
            val textJob = async { runCatchingCancellable { ocr.read(bitmap) }.getOrNull()?.text }
            val embedJob = async { runCatchingCancellable { embedder.embed(bitmap) }.getOrNull() }
            textJob.await() to embedJob.await()
        }
        val hits = repo.details(m.match(text, embedding))
        _state.update { it.copy(hits = hits, searched = true) }
    }

    companion object {
        const val FRAME_INTERVAL_MS = 700L
        private const val MAX_IMAGE_SIDE = 1600
    }
}
