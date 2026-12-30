package app.chevino.core.recognition

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.Log
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import app.chevino.core.common.Images
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.time.Year

/**
 * Prova manuale sul telefono: legge le foto in /sdcard/Download/chevino-fields con OCR, detector e parser
 * a più risoluzioni e scrive nel log (tag LabelBenchmark) un JSON per lettura, con tutti i campi e le righe OCR.
 */
class LabelBenchmarkDeviceTest {
    @Test
    fun leggeTutteLeFoto() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val names = shell("ls $SOURCE").decodeToString().lines().map { it.trim() }.filter { it.endsWith(".jpg", true) }.sorted()
        assumeTrue("nessuna foto in $SOURCE", names.isNotEmpty())
        val asset = { name: String -> context.assets.open(name).bufferedReader().use { it.readText() } }
        val parser = LabelParser(
            WineDictionary.fromJson(asset("denominations.json"), asset("grapes.json"), asset("producers.json")), Year.now().value,
        )
        val ocr = OcrEngine(context)
        val detector = LabelFieldDetector(context)
        for (name in names) {
            val original = File(context.cacheDir, "bench.jpg").apply { writeBytes(shell("cat $SOURCE/$name")) }
            for (side in SIDES) {
                val file = if (side == 0) original else File(context.cacheDir, "bench-$side.jpg").also { f ->
                    val bmp = checkNotNull(Images.decode(side) { original.inputStream() })
                    f.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 95, it) }
                    bmp.recycle()
                }
                val uri = Uri.fromFile(file)
                val start = System.currentTimeMillis()
                val page = ocr.read(uri)
                val ms = System.currentTimeMillis() - start
                val tagged = detector.tag(uri, page)
                val g = parser.parse(tagged)
                val lines = JSONArray()
                tagged.lines.forEach { l ->
                    lines.put(JSONArray(listOf(l.text, l.left.toInt(), l.top.toInt(), l.right.toInt(), l.bottom.toInt(), l.field?.name ?: "")))
                }
                val out = JSONObject()
                    .put("photo", name).put("side", side).put("ms", ms).put("w", page.width).put("h", page.height)
                    .put("producer", g.producer).put("name", g.name).put("denomination", g.denomination)
                    .put("vintage", g.vintage ?: 0).put("color", g.color?.key ?: "").put("confidence", g.confidence.toDouble())
                    .put("lines", lines).toString()
                // logcat taglia i messaggi oltre 4 kB: si spezza e si numera.
                val parts = out.chunked(CHUNK)
                parts.forEachIndexed { i, p -> Log.i(TAG, "$name#$side#$i#${parts.size}#$p") }
            }
        }
    }

    private fun shell(command: String): ByteArray {
        val fd = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command)
        return ParcelFileDescriptor.AutoCloseInputStream(fd).use { it.readBytes() }
    }

    private companion object {
        const val TAG = "LabelBenchmark"
        const val SOURCE = "/sdcard/Download/chevino-fields"
        const val CHUNK = 900
        /** Lato lungo in pixel; 0 = foto originale. */
        val SIDES = listOf(0, 2560, 1600, 1024)
    }
}
