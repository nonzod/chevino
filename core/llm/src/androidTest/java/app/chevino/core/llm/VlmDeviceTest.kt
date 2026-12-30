package app.chevino.core.llm

import android.net.Uri
import android.util.Log
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * Prova manuale sul telefono: richiede il modello già copiato nella cartella del pacchetto di test
 * e un'etichetta in files/label.jpg. Si salta se mancano.
 */
class VlmDeviceTest {
    @Test
    fun leggeUnEtichetta() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val manager = ModelManager(context)
        val label = File(context.filesDir, "label.jpg")
        assumeTrue("modello o etichetta mancanti", manager.isInstalled() && label.exists())
        val engine = VlmEngine(context, manager, kotlinx.coroutines.Dispatchers.IO)
        val fallback = VlmLabelFallback(engine, manager)
        val start = System.currentTimeMillis()
        val guess = withTimeout(180_000) { fallback.recognize(Uri.fromFile(label), "") }
        Log.i("VlmDeviceTest", "in ${System.currentTimeMillis() - start} ms: $guess")
        check(guess != null && guess.producer.isNotBlank()) { "nessun risultato: $guess" }
    }
}
