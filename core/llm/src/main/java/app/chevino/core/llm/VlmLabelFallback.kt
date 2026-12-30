package app.chevino.core.llm

import android.net.Uri
import app.chevino.core.model.WineColor
import app.chevino.core.model.WineStyle
import app.chevino.core.recognition.LabelAiFallback
import app.chevino.core.recognition.LabelGuess
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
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
            append("Read this label.")
            if (hint.isNotEmpty()) append("\nText found by OCR (may contain errors): ").append(hint)
        }
        val answer = engine.ask(photo, question, SYSTEM) ?: return null
        android.util.Log.i("ChevinoVlm", "lettura: $answer")
        return parse(answer)
    }

    override suspend fun validate(photo: Uri, proposed: LabelGuess, ocrText: String): LabelGuess? {
        val hint = ocrText.replace(Regex("\\s+"), " ").trim().take(OCR_HINT_CHARS)
        val current = buildJsonObject {
            put("producer", proposed.producer)
            put("name", proposed.name)
            put("denomination", proposed.denomination)
            put("region", proposed.region)
            put("country", proposed.country)
            put("color", proposed.color?.key.orEmpty())
            put("style", proposed.style?.key.orEmpty())
            put("vintage", proposed.vintage ?: 0)
            put("grapes", JsonArray(proposed.grapes.map(::JsonPrimitive)))
        }
        val question = buildString {
            append("A first automatic reading of this label gave this JSON, which may contain mistakes:\n")
            append(current.toString())
            append("\nCheck every field against the label and fix it. ")
            append("Keep values that are correct. Answer only with the corrected JSON.")
            if (hint.isNotEmpty()) append("\nText found by OCR (may contain errors): ").append(hint)
        }
        val answer = engine.ask(photo, question, SYSTEM) ?: return null
        android.util.Log.i("ChevinoVlm", "verifica: $answer")
        return parse(answer)
    }

    companion object {
        private const val OCR_HINT_CHARS = 400
        private const val RULES =
            "Very common mistake: producer and wine name swapped or split. " +
                "producer = who makes the wine: the winery or estate with its full name " +
                "(French labels: the whole \"Château X\" or \"Domaine X\" is the producer, never just \"Château\"; " +
                "Italian labels: Tenuta, Cantina, Azienda Agricola, Marchesi, or the name after \"imbottigliato da\"). " +
                "Text written in cursive or handwriting-style script (like a signature) is the producer's name. " +
                "Any text starting with \"Azienda Agricola\", \"Azienda Agraria\", \"Az.\", \"Az. Agr.\", \"Soc. Agr.\", " +
                "\"Coop\", \"Cooperativa\", \"Cantina Sociale\", \"Consorzio\", \"Produttori\" or \"Viticoltori\" is the producer, " +
                "even if printed small; then the biggest other text is usually the wine name. " +
                "name = the wine's own name (e.g. \"Sassicaia\", \"La Tâche\", \"Tignanello\"); for Bordeaux châteaux it is usually empty " +
                "or a second wine name. " +
                "denomination = the official appellation, ALWAYS a place name followed by its class: DOC, DOCG, IGT, IGP, DOP, " +
                "AOC, AOP, DO, DOCa (e.g. \"Trentino DOC\", \"Chianti Classico DOCG\", \"Toscana IGT\", \"Margaux AOC\"). " +
                "If the label writes the class in full (\"Denominazione di Origine Controllata\" = DOC, \"... e Garantita\" = DOCG, " +
                "\"Indicazione Geografica Tipica\" = IGT, \"Appellation ... Contrôlée\" = AOC), use the place name with the short class. " +
                "The denomination is never the wine's own name and never a grape variety alone (a grape is allowed only " +
                "inside an official name like \"Barbera d'Asti DOCG\"). Put grape varieties in grapes. " +
                "If no class is written on the label, denomination is \"\". " +
                "Medals, awards and guide stickers (e.g. \"Gambero Rosso\") are not wine data: never use their year as vintage."

        /** Uguale per tutte le etichette e prima della foto: il motore ne tiene lo stato e non la rilegge ogni volta. */
        private const val SYSTEM =
            "You read wine labels and extract data precisely. You never invent information. " +
                "Answer only with JSON on a single line, no spaces, no other text: " +
                "{\"producer\":\"\",\"name\":\"\",\"denomination\":\"\",\"region\":\"\",\"country\":\"\"," +
                "\"color\":\"white|rose|red\",\"style\":\"still|frizzante|sparkling\",\"vintage\":0,\"grapes\":[]}. " +
                RULES + " Use \"\" or 0 for anything not written on the label."

        private val json = Json { isLenient = true; ignoreUnknownKeys = true }

        private val pair = Regex("\"(\\w+)\"\\s*:\\s*(\"(?:[^\"\\\\]|\\\\.)*\"|\\d+|\\[[^\\[\\]]*])")

        /**
         * I campi leggibili di un JSON rovinato: i modelli piccoli a volte sbagliano la chiusura ("]\"}", "]》")
         * dopo aver letto bene l'etichetta.
         */
        private fun salvage(text: String): JsonObject = JsonObject(
            pair.findAll(text).mapNotNull { m ->
                runCatching { json.parseToJsonElement(m.groupValues[2]) }.getOrNull()?.let { m.groupValues[1] to it }
            }.toMap(),
        )

        /** Estrae il primo oggetto JSON dalla risposta (il modello a volte lo mette in ```json). */
        fun parse(answer: String, currentYear: Int = Year.now().value): LabelGuess? {
            val start = answer.indexOf('{')
            if (start < 0) return null
            val end = answer.lastIndexOf('}')
            val obj = (if (end > start) runCatching { json.parseToJsonElement(answer.substring(start, end + 1)).jsonObject }.getOrNull() else null)
                ?: salvage(answer.substring(start))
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
                color = WineColor.fromKey(str("color")),
                style = WineStyle.fromKey(str("style")),
                vintage = vintage,
                grapes = grapes.distinct().take(6),
                confidence = 0.8f,
                rawText = answer,
            )
            return guess.takeUnless { it.isEmpty }
        }

    }
}

