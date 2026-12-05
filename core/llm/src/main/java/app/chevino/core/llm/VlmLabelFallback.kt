package app.chevino.core.llm

import android.net.Uri
import app.chevino.core.model.WineType
import app.chevino.core.recognition.LabelAiFallback
import app.chevino.core.recognition.LabelGuess
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import java.time.Year
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class VlmLabelFallback @Inject constructor(
    private val engine: VlmEngine,
    private val models: ModelManager,
) : LabelAiFallback {

    override fun isAvailable(): Boolean = models.isEnabled() && engine.isReady()

    override suspend fun recognize(photo: Uri, ocrText: String): LabelGuess? {
        val hint = ocrText.replace(Regex("\\s+"), " ").trim().take(OCR_HINT_CHARS)
        val question = buildString {
            append(QUESTION)
            if (hint.isNotEmpty()) append("\nText found by OCR (may contain errors): ").append(hint)
        }
        val answer = engine.ask(photo, question, SYSTEM) ?: return null
        return parse(answer)
    }

    companion object {
        private const val OCR_HINT_CHARS = 400
        private const val SYSTEM = "You read wine labels and extract data precisely. You never invent information."
        private const val QUESTION =
            "Read this wine label. Answer only with JSON, no other text: " +
                "{\"producer\":\"\",\"name\":\"\",\"denomination\":\"\",\"region\":\"\",\"country\":\"\"," +
                "\"type\":\"red|white|rose|sparkling|sweet|fortified\",\"vintage\":0,\"grapes\":[]}. " +
                "producer = the winery or estate, with its full name as written (e.g. \"Château Margaux\", \"Tenuta San Guido\"). " +
                "name = the wine's own name, if any. denomination = the appellation (e.g. \"Barolo DOCG\", \"Bolgheri Sassicaia\"). " +
                "Use \"\" or 0 for anything not written on the label."

        private val json = Json { isLenient = true; ignoreUnknownKeys = true }

        /** Estrae il primo oggetto JSON dalla risposta (il modello a volte lo mette in ```json). */
        fun parse(answer: String, currentYear: Int = Year.now().value): LabelGuess? {
            val start = answer.indexOf('{')
            val end = answer.lastIndexOf('}')
            if (start < 0 || end <= start) return null
            val obj = runCatching { json.parseToJsonElement(answer.substring(start, end + 1)).jsonObject }.getOrNull() ?: return null
            fun str(key: String) = (obj[key] as? JsonPrimitive)?.contentOrNull?.trim()
                ?.takeUnless { it.equals("null", true) || it.equals("unknown", true) || it == "0" }.orEmpty()
            val vintage = (obj["vintage"] as? JsonPrimitive)?.let { it.intOrNull ?: it.contentOrNull?.trim()?.toIntOrNull() }
                ?.takeIf { it in 1900..currentYear }
            val grapes = (obj["grapes"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf(String::isNotEmpty) }
                ?: str("grapes").split(',', '/', '·').map { it.trim() }.filter { it.isNotEmpty() }
            val guess = LabelGuess(
                producer = str("producer"),
                name = str("name"),
                denomination = str("denomination"),
                region = str("region"),
                country = str("country"),
                type = type(str("type")),
                vintage = vintage,
                grapes = grapes.distinct().take(6),
                confidence = 0.8f,
                rawText = answer,
            )
            return guess.takeUnless { it.isEmpty }
        }

        private fun type(s: String): WineType? = when (s.lowercase().trim()) {
            "red", "rosso" -> WineType.ROSSO
            "white", "bianco" -> WineType.BIANCO
            "rose", "rosé", "rosato" -> WineType.ROSATO
            "sparkling", "spumante", "bollicine" -> WineType.BOLLICINE
            "sweet", "dolce", "dessert" -> WineType.DOLCE
            "fortified", "fortificato" -> WineType.FORTIFICATO
            else -> null
        }
    }
}

