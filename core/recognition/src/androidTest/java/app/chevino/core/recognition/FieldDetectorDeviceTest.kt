package app.chevino.core.recognition

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.test.platform.app.InstrumentationRegistry
import android.util.Log
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.time.Year

/**
 * Prova manuale sul telefono: legge le foto in /sdcard/Download/chevino-fields
 * (adb push foto.jpg /sdcard/Download/chevino-fields/) e confronta il produttore trovato senza e con
 * il detector dei campi. Le foto si copiano con la shell di adb, che le può leggere senza permessi.
 * Il riepilogo va nel log, tag FieldDetectorDeviceTest. Si salta se non ci sono foto.
 */
class FieldDetectorDeviceTest {
    @Test
    fun confrontaConESenzaCampi() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val photos = copyPhotos(context)
        assumeTrue("nessuna foto in $SOURCE", photos.isNotEmpty())

        val asset = { name: String -> context.assets.open(name).bufferedReader().use { it.readText() } }
        val parser = LabelParser(
            WineDictionary.fromJson(asset("denominations.json"), asset("grapes.json"), asset("producers.json")),
            Year.now().value,
        )
        val ocr = OcrEngine(context)
        val detector = LabelFieldDetector(context)
        check(detector.isAvailable()) { "detector dei campi non disponibile" }

        for (photo in photos) {
            val uri = Uri.fromFile(photo)
            val page = ocr.read(uri)
            val start = System.currentTimeMillis()
            val tagged = detector.tag(uri, page)
            val ms = System.currentTimeMillis() - start
            val without = parser.parse(page)
            val with = parser.parse(tagged)
            val producerLines = tagged.lines.filter { it.field == LabelField.PRODUCER }.joinToString(" | ") { it.text }
            val fields = tagged.lines.mapNotNull { it.field }.groupingBy { it }.eachCount()
            Log.i(TAG, "${photo.name}: ocr ${page.width}x${page.height}, ${page.lines.size} righe, campi $fields, $ms ms")
            Log.i(TAG, "  senza: '${without.producer}' / '${without.name}'   con: '${with.producer}' / '${with.name}'")
            Log.i(TAG, "  righe produttore: $producerLines")
        }
    }

    /** Copia nella cache del test le foto di [SOURCE], leggendole con la shell (che ha accesso alla memoria condivisa). */
    private fun copyPhotos(context: Context): List<File> {
        val dir = File(context.cacheDir, "fields").apply { deleteRecursively(); mkdirs() }
        val names = shell("ls $SOURCE").decodeToString().lines().map { it.trim() }
            .filter { it.substringAfterLast('.').lowercase() in setOf("jpg", "jpeg", "png") }
        return names.sorted().map { name -> File(dir, name).apply { writeBytes(shell("cat $SOURCE/$name")) } }
    }

    private fun shell(command: String): ByteArray {
        val fd = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command)
        return ParcelFileDescriptor.AutoCloseInputStream(fd).use { it.readBytes() }
    }

    private companion object {
        const val TAG = "FieldDetectorDeviceTest"
        const val SOURCE = "/sdcard/Download/chevino-fields"
    }
}
