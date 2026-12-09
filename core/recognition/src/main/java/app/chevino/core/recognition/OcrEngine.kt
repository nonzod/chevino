package app.chevino.core.recognition

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text as MlText
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.suspendCancellableCoroutine
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** OCR sul telefono con ML Kit (modello incluso nell'app, funziona offline). */
@Singleton
class OcrEngine @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val recognizer by lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }

    /** Da file (gestisce da solo la rotazione EXIF). */
    suspend fun read(uri: Uri): OcrPage = read(InputImage.fromFilePath(context, uri))

    /** Da un frame già ruotato (anteprima della fotocamera). */
    suspend fun read(bitmap: Bitmap, rotationDegrees: Int = 0): OcrPage = read(InputImage.fromBitmap(bitmap, rotationDegrees))

    suspend fun read(image: InputImage): OcrPage {
        val result: MlText = suspendCancellableCoroutine { cont ->
            recognizer.process(image)
                .addOnSuccessListener { cont.resume(it) }
                .addOnFailureListener { cont.resumeWithException(it) }
        }
        val lines = result.textBlocks.flatMap { block ->
            block.lines.map { line ->
                val box = line.boundingBox
                // L'altezza della riga approssima la dimensione del carattere: le scritte grandi contano di più.
                OcrLine(
                    line.text,
                    height = (box?.height() ?: 0).toFloat(),
                    top = (box?.top ?: 0).toFloat(),
                    left = (box?.left ?: 0).toFloat(),
                    right = (box?.right ?: 0).toFloat(),
                )
            }
        }.sortedBy { it.top }
        return OcrPage(lines, image.width, image.height)
    }
}
