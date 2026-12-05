package app.chevino.core.llm

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.util.Log
import androidx.exifinterface.media.ExifInterface
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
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
) {
    private val executor = Executors.newSingleThreadExecutor { r -> Thread(r, "chevino-vlm").apply { priority = Thread.NORM_PRIORITY } }

    fun isReady(): Boolean = models.isInstalled() && LlmNative.ensureInit(context)

    /** Chiede al modello [question] sull'immagine [photo]. Cancellare la coroutine interrompe la generazione. */
    suspend fun ask(photo: Uri, question: String, system: String): String? {
        val rgb = decode(photo) ?: return null
        Log.i(TAG, "foto ${rgb.width}x${rgb.height}, avvio il modello")
        val prompt = "<|im_start|>system\n$system<|im_end|>\n<|im_start|>user\n${LlmNative.marker}$question<|im_end|>\n<|im_start|>assistant\n"
        return suspendCancellableCoroutine { cont -> run(cont, rgb, prompt) }
    }

    private fun run(cont: CancellableContinuation<String?>, image: Rgb, prompt: String) {
        val handle = AtomicLong(0)
        val cancelled = AtomicBoolean(false)
        cont.invokeOnCancellation {
            cancelled.set(true)
            handle.get().takeIf { it != 0L }?.let(LlmNative::nativeCancel)
        }
        executor.execute {
            if (cancelled.get()) return@execute
            val start = System.currentTimeMillis()
            try {
                check(LlmNative.ensureInit(context)) { "librerie native non disponibili" }
                val variant = checkNotNull(models.activeVariant()) { "nessun modello installato" }
                Log.i(TAG, "modello ${variant.displayName}")
                val threads = Runtime.getRuntime().availableProcessors().coerceIn(2, 4)
                val h = LlmNative.nativeLoad(
                    models.modelFile(variant).path, models.projectorFile(variant).path,
                    threads, VlmModel.CONTEXT, VlmModel.IMAGE_MAX_TOKENS,
                )
                check(h != 0L) { "modello non caricato" }
                handle.set(h)
                try {
                    if (cancelled.get()) return@execute
                    val out = LlmNative.nativeGenerate(h, image.bytes, image.width, image.height, prompt, VlmModel.MAX_OUTPUT_TOKENS)
                    Log.i(TAG, "risposta in ${System.currentTimeMillis() - start} ms")
                    if (cont.isActive) cont.resume(out?.decodeToString())
                } finally {
                    handle.set(0)
                    LlmNative.nativeFree(h)
                }
            } catch (t: Throwable) {
                Log.e(TAG, "errore del modello", t)
                if (cont.isActive) cont.resumeWithException(t)
            }
        }
    }

    private class Rgb(val bytes: ByteArray, val width: Int, val height: Int)

    /** Legge la foto ruotata secondo l'EXIF e ridotta: il modello la ridimensiona comunque. */
    private fun decode(uri: Uri): Rgb? {
        val resolver = context.contentResolver
        // Con inJustDecodeBounds decodeStream restituisce sempre null: contano solo outWidth/outHeight.
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        val stream = resolver.openInputStream(uri) ?: run { Log.w(TAG, "foto non apribile: $uri"); return null }
        stream.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) { Log.w(TAG, "foto non leggibile: $uri"); return null }
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_SIDE) sample *= 2
        val bmp = resolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample; inPreferredConfig = Bitmap.Config.ARGB_8888 })
        } ?: run { Log.w(TAG, "decodifica fallita: $uri"); return null }
        val rotation = runCatching {
            resolver.openInputStream(uri)?.use { ExifInterface(it).rotationDegrees } ?: 0
        }.getOrDefault(0)
        val scale = MAX_SIDE.toFloat() / maxOf(bmp.width, bmp.height)
        val m = Matrix().apply {
            if (scale < 1f) postScale(scale, scale)
            if (rotation != 0) postRotate(rotation.toFloat())
        }
        val img = if (m.isIdentity) bmp else Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true).also { if (it !== bmp) bmp.recycle() }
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
    }
}
