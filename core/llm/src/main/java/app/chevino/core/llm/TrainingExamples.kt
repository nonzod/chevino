package app.chevino.core.llm

import android.content.Context
import android.net.Uri
import app.chevino.core.common.runCatchingCancellable
import app.chevino.core.recognition.RecognitionResult
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import javax.inject.Inject
import javax.inject.Singleton

/** I campi di un'etichetta, come testo semplice (formato stabile per l'addestramento). */
@Serializable
data class LabelFields(
    val producer: String = "",
    val name: String = "",
    val denomination: String = "",
    val region: String = "",
    val country: String = "",
    /** white, rose, red o "" (gli esempi più vecchi hanno invece "type": red, white, rose, sparkling, sweet, fortified). */
    val color: String = "",
    /** still, frizzante, sparkling o "". */
    val style: String = "",
    val vintage: Int? = null,
    val grapes: List<String> = emptyList(),
)

/**
 * Un esempio: la foto dell'etichetta, cosa ha letto l'app ([recognized], da [source]) e i campi
 * confermati dall'utente ([confirmed]). Le differenze sono le correzioni da cui imparare.
 */
@Serializable
data class TrainingExample(
    val id: String,
    val createdAt: Long,
    /** File in photos/ dentro la cartella degli esempi. */
    val photo: String,
    val ocrText: String,
    val source: String,
    val model: String? = null,
    val recognized: LabelFields,
    val confirmed: LabelFields,
) {
    val corrected: Boolean get() = recognized != confirmed
}

data class TrainingStats(val total: Int = 0, val corrected: Int = 0)

/**
 * Raccoglie gli esempi per specializzare in futuro il modello sulle etichette dell'utente.
 * Restano sul telefono (fuori da sync e backup) finché l'utente non li esporta.
 */
@Singleton
class TrainingExamples @Inject constructor(@ApplicationContext private val context: Context) {
    private val dir get() = File(context.filesDir, "training").apply { mkdirs() }
    private val photosDir get() = File(dir, "photos").apply { mkdirs() }
    private val file get() = File(dir, FILE)
    private val prefs = context.getSharedPreferences("ai_model", Context.MODE_PRIVATE)
    private val mutex = Mutex()
    private val json = Json { encodeDefaults = true; ignoreUnknownKeys = true }

    private val _stats = MutableStateFlow(TrainingStats())
    val stats: StateFlow<TrainingStats> = _stats.asStateFlow()

    private val _enabled = MutableStateFlow(prefs.getBoolean(KEY_ENABLED, true))
    val enabled: StateFlow<Boolean> = _enabled.asStateFlow()

    fun setEnabled(value: Boolean) {
        prefs.edit().putBoolean(KEY_ENABLED, value).apply()
        _enabled.value = value
    }

    suspend fun refresh() = withContext(Dispatchers.IO) { _stats.value = compute() }

    suspend fun record(
        photo: File,
        ocrText: String,
        source: RecognitionResult.Source,
        model: String?,
        recognized: LabelFields,
        confirmed: LabelFields,
    ) = withContext(Dispatchers.IO) {
        if (!_enabled.value || !photo.isFile) return@withContext
        mutex.withLock {
            val id = UUID.randomUUID().toString()
            val name = "$id.jpg"
            photo.copyTo(File(photosDir, name), overwrite = true)
            val example = TrainingExample(id, System.currentTimeMillis(), "photos/$name", ocrText.take(MAX_OCR_CHARS), source.name, model, recognized, confirmed)
            file.appendText(json.encodeToString(TrainingExample.serializer(), example) + "\n")
            _stats.value = compute()
        }
    }

    /** Zip con examples.jsonl, photos/ e un README che spiega il formato. */
    suspend fun export(target: Uri): Int = withContext(Dispatchers.IO) {
        mutex.withLock {
            val examples = read()
            val out = context.contentResolver.openOutputStream(target, "wt") ?: throw java.io.IOException("cannot open $target")
            ZipOutputStream(out).use { zip ->
                zip.putNextEntry(ZipEntry("README.txt"))
                zip.write(README.toByteArray())
                zip.closeEntry()
                zip.putNextEntry(ZipEntry(FILE))
                if (file.exists()) file.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
                zip.setLevel(0)
                for (e in examples) {
                    val f = File(dir, e.photo)
                    if (!f.isFile) continue
                    zip.putNextEntry(ZipEntry(e.photo))
                    f.inputStream().use { it.copyTo(zip) }
                    zip.closeEntry()
                }
            }
            examples.size
        }
    }

    suspend fun clear() = withContext(Dispatchers.IO) {
        mutex.withLock {
            dir.deleteRecursively()
            _stats.value = TrainingStats()
        }
    }

    private fun read(): List<TrainingExample> =
        if (!file.exists()) emptyList()
        else file.readLines().mapNotNull { l -> runCatchingCancellable { json.decodeFromString(TrainingExample.serializer(), l) }.getOrNull() }

    private fun compute(): TrainingStats = read().let { l -> TrainingStats(l.size, l.count { it.corrected }) }

    companion object {
        private const val FILE = "examples.jsonl"
        private const val MAX_OCR_CHARS = 4000
        private const val KEY_ENABLED = "collect_examples"
        private val README = """
            Chevino - esempi di etichette per l'addestramento

            examples.jsonl: un esempio per riga (JSON).
              photo       foto dell'etichetta (fronte), in photos/
              ocrText     testo letto dall'OCR sul telefono
              source      "OCR" o "AI": chi ha prodotto 'recognized'
              model       modello AI usato, se presente
              recognized  campi letti automaticamente
              confirmed   campi confermati dall'utente (la risposta giusta)

            Per un fine-tuning (es. LoRA su Qwen3-VL) usare 'photo' come immagine e 'confirmed'
            come JSON di risposta. Gli esempi con recognized != confirmed sono i più utili.
        """.trimIndent()
    }
}
