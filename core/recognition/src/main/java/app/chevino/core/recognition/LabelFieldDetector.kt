package app.chevino.core.recognition

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import app.chevino.core.common.Images
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.objectdetector.ObjectDetector
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Campi dell'etichetta che il detector sa riconoscere ([id]: nome della classe nel modello). */
enum class LabelField(val id: String) {
    PRODUCER("producer"),
    VINTAGE("vintage"),
    APPELLATION("appellation"),
    QUALITY("quality"),
    TYPE("type"),
    ALCOHOL("alcohol"),
    COUNTRY("country"),
    ESTABLISHED("established"),
    LOGO("logo"),
    ;

    companion object {
        fun of(id: String?): LabelField? = entries.firstOrNull { it.id == id }
    }
}

/** Rettangolo in pixel. */
data class Box(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val width: Float get() = right - left
    val height: Float get() = bottom - top
    fun contains(x: Float, y: Float) = x in left..right && y in top..bottom
}

/** Riquadro di un campo, in pixel dell'immagine letta dall'OCR. */
data class FieldBox(val field: LabelField, val score: Float, val box: Box)

/**
 * Trova sull'etichetta i riquadri dei campi (produttore, annata, denominazione...) con un piccolo modello
 * di detection sul telefono (label_fields.tflite, addestrato su "Wine Label Detection", CC BY 4.0), e
 * segna ogni riga OCR con il campo in cui cade. Il modello ha visto etichette già ritagliate: prima di
 * cercare i campi si ritaglia la foto attorno al testo letto dall'OCR.
 * Se il modello manca o qualcosa va storto, le righe restano senza campo.
 */
@Singleton
class LabelFieldDetector @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val detector: ObjectDetector? by lazy {
        if (context.assets.list("")?.contains(MODEL) != true) return@lazy null
        try {
            ObjectDetector.createFromOptions(
                context,
                ObjectDetector.ObjectDetectorOptions.builder()
                    .setBaseOptions(BaseOptions.builder().setModelAssetPath(MODEL).build())
                    .setRunningMode(RunningMode.IMAGE)
                    .setScoreThreshold(MIN_SCORE)
                    .setMaxResults(MAX_RESULTS)
                    .build(),
            )
        } catch (e: Throwable) {
            // MediaPipe non caricabile (librerie native, classi tolte da R8) o modello non valido.
            Log.w(TAG, "detector dei campi non disponibile", e)
            null
        }
    }

    /** Bloccante (file e librerie native): chiamarlo fuori dal main. */
    fun isAvailable(): Boolean = detector != null

    /** [page] con le righe segnate dal campo in cui cadono. Bloccante: chiamarlo fuori dal main. */
    fun tag(photo: Uri, page: OcrPage): OcrPage {
        if (page.lines.isEmpty() || page.width <= 0 || page.height <= 0 || detector == null) return page
        val boxes = try {
            detect(photo, page)
        } catch (e: Exception) {
            Log.w(TAG, "detection dei campi fallita: $photo", e)
            emptyList()
        }
        return if (boxes.isEmpty()) page else tagLines(page, boxes)
    }

    private fun detect(photo: Uri, page: OcrPage): List<FieldBox> {
        val bitmap = Images.decode(DECODE_SIDE) { context.contentResolver.openInputStream(photo) } ?: return emptyList()
        try {
            // Stessa immagine dell'OCR, ridotta: se le proporzioni non tornano (rotazione diversa) meglio non tentare.
            val scale = bitmap.width.toFloat() / page.width
            if (abs(bitmap.height.toFloat() / page.height - scale) > scale * 0.02f) return emptyList()
            val text = textArea(page) ?: return emptyList()
            val x = (text.left * scale).roundToInt().coerceIn(0, bitmap.width - 1)
            val y = (text.top * scale).roundToInt().coerceIn(0, bitmap.height - 1)
            val w = (text.width * scale).roundToInt().coerceIn(1, bitmap.width - x)
            val h = (text.height * scale).roundToInt().coerceIn(1, bitmap.height - y)
            val cropped = Bitmap.createBitmap(bitmap, x, y, w, h)
            try {
                val result = synchronized(this) { detector!!.detect(BitmapImageBuilder(cropped).build()) }
                return result.detections().mapNotNull { d ->
                    val category = d.categories().maxByOrNull { it.score() } ?: return@mapNotNull null
                    val field = LabelField.of(category.categoryName()) ?: return@mapNotNull null
                    val b = d.boundingBox()
                    // Dal ritaglio ridotto ai pixel dell'immagine dell'OCR.
                    FieldBox(field, category.score(), Box((b.left + x) / scale, (b.top + y) / scale, (b.right + x) / scale, (b.bottom + y) / scale))
                }
            } finally {
                if (cropped !== bitmap) cropped.recycle()
            }
        } finally {
            bitmap.recycle()
        }
    }

    companion object {
        private const val TAG = "LabelFieldDetector"
        const val MODEL = "label_fields.tflite"
        private const val MIN_SCORE = 0.35f
        private const val MAX_RESULTS = 20
        private const val DECODE_SIDE = 1280
        /** Margine attorno al testo, in proporzione: l'etichetta ha bordi e il modello li ha visti. */
        private const val MARGIN = 0.08f

        /** L'area occupata dal testo, allargata del margine; null se non c'è testo con posizione. */
        internal fun textArea(page: OcrPage): Box? {
            val lines = page.lines.filter { it.right > it.left && it.height > 0f }
            if (lines.isEmpty()) return null
            val r = Box(lines.minOf { it.left }, lines.minOf { it.top }, lines.maxOf { it.right }, lines.maxOf { it.bottom })
            val padX = r.width * MARGIN
            val padY = r.height * MARGIN
            return Box(
                max(0f, r.left - padX), max(0f, r.top - padY),
                min(page.width.toFloat(), r.right + padX), min(page.height.toFloat(), r.bottom + padY),
            )
        }

        /**
         * Ogni riga prende il campo del riquadro più sicuro che ne contiene il centro.
         * Funzione pura: si testa senza Android.
         */
        internal fun tagLines(page: OcrPage, boxes: List<FieldBox>): OcrPage = page.copy(
            lines = page.lines.map { line ->
                val cx = (line.left + line.right) / 2f
                val cy = line.top + line.height / 2f
                val best = boxes.filter { it.box.contains(cx, cy) }.maxByOrNull { it.score }
                if (best == null) line else line.copy(field = best.field)
            },
        )
    }
}
