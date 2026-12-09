package app.chevino.core.recognition

import android.content.Context
import android.graphics.Bitmap
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.imageembedder.ImageEmbedder
import app.chevino.core.common.Images
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Impronta visiva di un'immagine (MobileNet-V3 small, sul telefono): due foto della stessa
 * etichetta hanno vettori vicini. Serve a "Cerca nel DB" anche quando l'OCR legge poco.
 */
@Singleton
class LabelEmbedder @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val embedder: ImageEmbedder by lazy {
        ImageEmbedder.createFromOptions(
            context,
            ImageEmbedder.ImageEmbedderOptions.builder()
                .setBaseOptions(BaseOptions.builder().setModelAssetPath(MODEL).build())
                .setRunningMode(RunningMode.IMAGE)
                .setL2Normalize(true)
                .setQuantize(false)
                .build(),
        )
    }

    /** Vettore normalizzato (lunghezza 1): il prodotto scalare è la similarità coseno. */
    @Synchronized
    fun embed(bitmap: Bitmap): FloatArray = try {
        embedder.embed(BitmapImageBuilder(bitmap).build()).embeddingResult().embeddings()[0].floatEmbedding()
    } catch (e: LinkageError) {
        // MediaPipe non caricabile (librerie native, classi tolte da R8): è un Error, che nessuno intercetta
        // e farebbe crashare il salvataggio del vino. Come eccezione, l'impronta manca e basta.
        throw IllegalStateException("MediaPipe non disponibile", e)
    }

    /** null se il file non è un'immagine leggibile. Bloccante. */
    fun embed(file: File): FloatArray? {
        // Le foto dell'archivio sono già raddrizzate: niente EXIF.
        val bitmap = Images.decode(INPUT_SIDE, applyExif = false) { file.takeIf(File::isFile)?.inputStream() } ?: return null
        return try { embed(bitmap) } finally { bitmap.recycle() }
    }

    companion object {
        private const val MODEL = "mobilenet_v3_small_embedder.tflite"
        private const val INPUT_SIDE = 448
    }
}
