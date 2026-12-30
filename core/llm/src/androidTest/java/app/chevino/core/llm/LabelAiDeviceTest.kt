package app.chevino.core.llm

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.test.core.app.ApplicationProvider
import app.chevino.core.recognition.LabelFieldDetector
import app.chevino.core.recognition.LabelRecognizer
import app.chevino.core.recognition.OcrEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * Prova manuale sul telefono della lettura completa (OCR, detector, AI e unione) sulle foto in files/fields.
 * Richiede il modello già copiato nella cartella del pacchetto di test; si salta se mancano modello o foto.
 * Un JSON per foto nel log, tag LabelAiBenchmark.
 */
class LabelAiDeviceTest {
    @Test
    fun leggeTutteLeFoto() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val manager = ModelManager(context)
        val photos = File(context.filesDir, "fields").listFiles { f -> f.extension == "jpg" }.orEmpty().sorted()
        assumeTrue("modello o foto mancanti", manager.isInstalled() && photos.isNotEmpty())
        val fallback = VlmLabelFallback(VlmEngine(context, manager, Dispatchers.IO), manager)
        val recognizer = LabelRecognizer(context, OcrEngine(context), fallback, LabelFieldDetector(context), Dispatchers.Default, Dispatchers.IO)
        for (photo in photos) {
            val start = System.currentTimeMillis()
            val r = recognizer.recognize(listOf(Uri.fromFile(photo)))
            val g = r.guess
            Log.i(
                "LabelAiBenchmark",
                JSONObject().put("photo", photo.name).put("ms", System.currentTimeMillis() - start).put("source", r.source.name)
                    .put("producer", g.producer).put("name", g.name).put("denomination", g.denomination)
                    .put("vintage", g.vintage ?: 0).put("color", g.color?.key ?: "").put("grapes", JSONArray(g.grapes)).toString(),
            )
        }
    }
}
