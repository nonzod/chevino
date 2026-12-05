package app.chevino.ui.search

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.chevino.core.data.search.SearchHit
import app.chevino.core.data.search.SearchRepository
import app.chevino.core.data.search.WineMatcher
import app.chevino.core.recognition.LabelEmbedder
import app.chevino.core.recognition.OcrEngine
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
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
) : ViewModel() {
    private val matcher: StateFlow<WineMatcher?> =
        repo.observeMatcher().stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val _state = MutableStateFlow(SearchUiState())
    val state: StateFlow<SearchUiState> = _state.asStateFlow()

    val indexSize: StateFlow<Int?> = MutableStateFlow<Int?>(null).also { flow ->
        viewModelScope.launch { matcher.collect { flow.value = it?.size } }
    }

    private val busy = AtomicBoolean(false)
    @Volatile private var lastRun = 0L

    /** Chiamato dall'analizzatore della fotocamera: decide se il fotogramma va elaborato. */
    fun wantsFrame(): Boolean =
        !_state.value.paused && !busy.get() && System.currentTimeMillis() - lastRun >= FRAME_INTERVAL_MS && matcher.value != null

    /** [bitmap] già ruotata nel verso giusto; viene riciclata qui. */
    fun analyzeFrame(bitmap: Bitmap) {
        if (!busy.compareAndSet(false, true)) { bitmap.recycle(); return }
        lastRun = System.currentTimeMillis()
        viewModelScope.launch {
            try {
                analyze(bitmap)
            } finally {
                bitmap.recycle()
                busy.set(false)
            }
        }
    }

    fun analyzeImage(uri: Uri) {
        _state.update { it.copy(paused = true) }
        viewModelScope.launch {
            val bitmap = withContext(Dispatchers.IO) { runCatching { decode(uri) }.getOrNull() } ?: return@launch
            busy.set(true)
            try { analyze(bitmap) } finally { bitmap.recycle(); busy.set(false) }
        }
    }

    fun togglePause() = _state.update { it.copy(paused = !it.paused) }

    private suspend fun analyze(bitmap: Bitmap) = withContext(Dispatchers.Default) {
        val m = matcher.value ?: return@withContext
        val textJob = async { runCatching { ocr.read(bitmap) }.getOrNull()?.text }
        val embedJob = async { runCatching { embedder.embed(bitmap) }.getOrNull() }
        val text = textJob.await()
        val embedding = embedJob.await()
        val scores = m.match(text, embedding)
        val hits = repo.details(scores)
        _state.update { it.copy(hits = hits, searched = true) }
    }

    private fun decode(uri: Uri): Bitmap {
        val bmp = if (Build.VERSION.SDK_INT >= 28) {
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { d, info, _ ->
                d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val longest = maxOf(info.size.width, info.size.height)
                if (longest > 1600) d.setTargetSampleSize(longest / 1600 + 1)
            }
        } else {
            @Suppress("DEPRECATION")
            MediaStore.Images.Media.getBitmap(context.contentResolver, uri)
        }
        return bmp
    }

    companion object {
        const val FRAME_INTERVAL_MS = 700L

        fun rotate(src: Bitmap, degrees: Int): Bitmap {
            if (degrees == 0) return src
            val m = Matrix().apply { postRotate(degrees.toFloat()) }
            return Bitmap.createBitmap(src, 0, 0, src.width, src.height, m, true).also { if (it !== src) src.recycle() }
        }
    }
}
