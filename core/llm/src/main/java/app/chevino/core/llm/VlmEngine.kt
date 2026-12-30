package app.chevino.core.llm

import android.content.Context
import android.net.Uri
import android.util.Log
import app.chevino.core.common.IoDispatcher
import app.chevino.core.common.Images
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.Executors
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Esegue il modello visivo: carica, genera, libera. Una richiesta alla volta su un thread dedicato.
 * Il modello resta in RAM solo durante la richiesta (~2 GB): i file sono mappati in memoria, quindi
 * le richieste successive ricaricano in fretta dalla cache del sistema.
 */
@Singleton
class VlmEngine @Inject constructor(
    @ApplicationContext private val context: Context,
    private val models: ModelManager,
    @IoDispatcher private val io: CoroutineDispatcher,
) {
    private val executor = Executors.newSingleThreadExecutor { r -> Thread(r, "chevino-vlm").apply { priority = Thread.NORM_PRIORITY } }

    /** Bloccante: controlla i file del modello e carica le librerie native. */
    fun isReady(): Boolean = models.isInstalled() && LlmNative.ensureInit(context)

    /** Chiede al modello [question] sull'immagine [photo]. Cancellare la coroutine interrompe la generazione. */
    suspend fun ask(photo: Uri, question: String, system: String): String? {
        val rgb = withContext(io) { decode(photo) } ?: return null
        Log.i(TAG, "foto ${rgb.width}x${rgb.height}, avvio il modello")
        val prompt = "<|im_start|>system\n$system<|im_end|>\n<|im_start|>user\n${LlmNative.marker}$question<|im_end|>\n<|im_start|>assistant\n"
        return suspendCancellableCoroutine { cont -> run(cont, rgb, prompt) }
    }

    private fun run(cont: CancellableContinuation<String?>, image: Rgb, prompt: String) {
        val job = NativeJob()
        cont.invokeOnCancellation { job.cancel() }
        executor.execute {
            if (job.cancelled) return@execute
            val start = System.currentTimeMillis()
            try {
                check(LlmNative.ensureInit(context)) { "librerie native non disponibili" }
                val variant = checkNotNull(models.activeVariant()) { "nessun modello installato" }
                Log.i(TAG, "modello ${variant.displayName}")
                val threads = Runtime.getRuntime().availableProcessors().coerceIn(MIN_THREADS, MAX_THREADS)
                val h = LlmNative.nativeLoad(
                    models.modelFile(variant).path, models.projectorFile(variant).path,
                    threads, VlmModel.CONTEXT, VlmModel.IMAGE_MAX_TOKENS,
                )
                check(h != 0L) { "modello non caricato" }
                if (!job.attach(h)) return@execute
                try {
                    val out = LlmNative.nativeGenerate(h, image.bytes, image.width, image.height, prompt, VlmModel.MAX_OUTPUT_TOKENS, prefixFile(variant).path)
                    Log.i(TAG, "risposta in ${System.currentTimeMillis() - start} ms")
                    if (cont.isActive) cont.resume(out?.decodeToString())
                } finally {
                    job.release()
                }
            } catch (t: Throwable) {
                Log.e(TAG, "errore del modello", t)
                if (cont.isActive) cont.resumeWithException(t)
            }
        }
    }

    /** Stato del modello dopo le istruzioni: diverso per variante, e nella cache perché si può sempre rifare. */
    private fun prefixFile(v: VlmVariant) = File(context.cacheDir, "vlm-${v.id}-${v.revision.take(8)}.state")

    /**
     * Handle nativo condiviso tra il thread del modello e chi cancella. Cancellazione e liberazione
     * avvengono sotto lo stesso lock: nativeCancel non può mai arrivare su un handle già liberato.
     */
    private class NativeJob {
        private var handle = 0L
        @Volatile var cancelled = false
            private set

        /** Registra il modello caricato; se nel frattempo è arrivata la cancellazione lo libera subito. */
        @Synchronized
        fun attach(h: Long): Boolean {
            if (cancelled) {
                LlmNative.nativeFree(h)
                return false
            }
            handle = h
            return true
        }

        @Synchronized
        fun cancel() {
            cancelled = true
            if (handle != 0L) LlmNative.nativeCancel(handle)
        }

        @Synchronized
        fun release() {
            val h = handle
            handle = 0L
            if (h != 0L) LlmNative.nativeFree(h)
        }
    }

    private class Rgb(val bytes: ByteArray, val width: Int, val height: Int)

    /** Legge la foto raddrizzata secondo l'EXIF e ridotta: il modello la ridimensiona comunque. */
    private fun decode(uri: Uri): Rgb? {
        val img = Images.decode(MAX_SIDE) { context.contentResolver.openInputStream(uri) }
            ?: run { Log.w(TAG, "foto non leggibile: $uri"); return null }
        val w = img.width
        val h = img.height
        val px = IntArray(w * h).also { img.getPixels(it, 0, w, 0, 0, w, h) }
        img.recycle()
        val rgb = ByteArray(w * h * 3)
        for (i in px.indices) {
            val p = px[i]
            rgb[i * 3] = (p shr 16).toByte()
            rgb[i * 3 + 1] = (p shr 8).toByte()
            rgb[i * 3 + 2] = p.toByte()
        }
        return Rgb(rgb, w, h)
    }

    private companion object {
        const val TAG = "ChevinoVlm"
        const val MAX_SIDE = 1024
        const val MIN_THREADS = 2
        const val MAX_THREADS = 4
    }
}
