package app.chevino.core.recognition

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.imageembedder.ImageEmbedder
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.max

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
    fun embed(bitmap: Bitmap): FloatArray =
        embedder.embed(BitmapImageBuilder(bitmap).build()).embeddingResult().embeddings()[0].floatEmbedding()

    fun embed(file: File): FloatArray? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        if (bounds.outWidth <= 0) return null
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= INPUT_SIDE) sample *= 2
        val bitmap = BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
        return try { embed(bitmap) } finally { bitmap.recycle() }
    }

    companion object {
        private const val MODEL = "mobilenet_v3_small_embedder.tflite"
        private const val INPUT_SIDE = 448
    }
}
