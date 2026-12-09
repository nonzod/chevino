package app.chevino.core.recognition

import android.content.Context
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import android.util.Log
import app.chevino.core.common.DefaultDispatcher
import app.chevino.core.common.IoDispatcher
import app.chevino.core.common.runCatchingCancellable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.time.Year
import javax.inject.Inject
import javax.inject.Singleton

data class RecognitionResult(
    val guess: LabelGuess,
    /** Testo OCR di ogni foto, nello stesso ordine delle foto passate. */
    val ocrTexts: List<String>,
    /** Da quale motore viene il risultato. */
    val source: Source,
) {
    enum class Source { OCR, AI }
}

/**
 * Prova a riconoscere il vino dalle foto: prima OCR + euristiche; se il risultato è povero
 * e c'è un [LabelAiFallback] disponibile, chiede a lui.
 */
@Singleton
class LabelRecognizer @Inject constructor(
    @ApplicationContext private val context: Context,
    private val ocr: OcrEngine,
    private val aiFallback: LabelAiFallback,
    private val fieldDetector: LabelFieldDetector,
    @DefaultDispatcher private val compute: CoroutineDispatcher,
    @IoDispatcher private val io: CoroutineDispatcher,
) : WineLabelReader {
    /** Dizionario letto dagli asset alla prima richiesta: usarlo fuori dal main ([recognize] lo fa). */
    val dictionary: WineDictionary by lazy {
        // I produttori sono un aiuto in più: se il file manca o non si legge, si va avanti senza.
        val producers = runCatching { asset("producers.json") }.onFailure { Log.w(TAG, "producers.json non letto", it) }.getOrNull()
        WineDictionary.fromJson(asset("denominations.json"), asset("grapes.json"), producers)
    }
    private val parser by lazy { LabelParser(dictionary, Year.now().value) }

    private fun asset(name: String) = context.assets.open(name).bufferedReader().use { it.readText() }

    fun parse(page: OcrPage): LabelGuess = parser.parse(page)

    /** true se il modello AI è installato e attivo. Legge file e librerie native: mai sul main. */
    override suspend fun aiAvailable(): Boolean = withContext(io) { aiFallback.isAvailable() }

    override suspend fun recognize(photos: List<Uri>, allowAi: Boolean, forceAi: Boolean): RecognitionResult = withContext(compute) {
        val pages = photos.mapIndexed { i, uri ->
            val page = runCatchingCancellable { ocr.read(uri) }
                .onFailure { Log.w(TAG, "OCR fallito: $uri", it) }
                .getOrDefault(OcrPage(emptyList()))
            // I campi (produttore, annata...) solo sul fronte: il retro ha soprattutto testo legale.
            if (i == 0) withContext(io) { fieldDetector.tag(uri, page) } else page
        }
        val guess = pages.map(parser::parse).reduceOrNull { acc, g -> acc.mergedWith(g) } ?: LabelGuess()
        val texts = pages.map { it.text }

        val weak = guess.confidence < LabelParser.LOW_CONFIDENCE
        if (allowAi && (weak || forceAi) && photos.isNotEmpty() && aiAvailable()) {
            val ai = try {
                aiFallback.recognize(photos.first(), texts.firstOrNull().orEmpty())?.let(::normalizeAi)
                    ?.completedWith(guess)?.withDenominationFrom(guess)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "riconoscimento AI fallito", e)
                null
            }
            if (ai != null && !ai.isEmpty) {
                // L'AI vince sui campi che trova; l'OCR completa quelli mancanti.
                return@withContext RecognitionResult(ai.mergedWith(guess), texts, RecognitionResult.Source.AI)
            }
        }
        RecognitionResult(guess, texts, RecognitionResult.Source.OCR)
    }

    /**
     * Chiede al modello AI di controllare una lettura già fatta (OCR o correzioni dell'utente)
     * e di correggerne i campi, soprattutto produttore e nome scambiati. null se non disponibile o fallito.
     */
    override suspend fun validate(photos: List<Uri>, proposed: LabelGuess, ocrTexts: List<String>): LabelGuess? = withContext(compute) {
        if (photos.isEmpty() || !aiAvailable()) return@withContext null
        try {
            aiFallback.validate(photos.first(), proposed, ocrTexts.firstOrNull().orEmpty())?.let(::normalizeAi)
                ?.completedWith(proposed)
                ?.let { g ->
                    val ocr = ocrTexts.firstOrNull()?.let { parse(OcrPage(it.lines().map { l -> OcrLine(l, 1f) })) } ?: LabelGuess()
                    g.completedWith(ocr).withDenominationFrom(ocr)
                }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "verifica AI fallita", e)
            null
        }
    }

    /** Allinea la risposta del modello al dizionario: denominazione ufficiale, regione, paese, tipo. */
    internal fun normalizeAi(ai: LabelGuess): LabelGuess {
        val fromDict = if (ai.denomination.isBlank()) LabelGuess()
        else parser.parse(OcrPage(listOf(OcrLine(ai.denomination, 1f))))
        // La denominazione vale solo se è nel dizionario o porta la sua classe (DOC, DOCG, IGT, AOC…):
        // così non passano il nome del vino o un vitigno messi al suo posto.
        val denomination = fromDict.denomination.takeUnless {
            Text.normalize(it) == Text.normalize(ai.name) && !CLASS_SUFFIX.containsMatchIn(it)
        }.orEmpty()
        val known = dictionary.grapes.map { it.second.name }
        val (aiProducer, name) = fixProducerName(Text.smartCase(ai.producer), Text.smartCase(ai.name))
        // Il modello sbaglia a volte qualche lettera di un nome noto: si prende la grafia del dizionario.
        val producer = aiProducer.takeIf { it.isNotBlank() }?.let { dictionary.closestProducer(it)?.name } ?: aiProducer
        return ai.copy(
            producer = producer,
            name = name,
            denomination = denomination,
            region = ai.region.ifBlank { fromDict.region },
            country = ai.country.ifBlank { fromDict.country },
            color = ai.color ?: fromDict.color,
            style = ai.style ?: fromDict.style,
            grapes = ai.grapes.map { g -> known.firstOrNull { Text.normalize(it) == Text.normalize(g) } ?: Text.smartCase(g) },
            confidence = maxOf(ai.confidence, 0.7f),
        )
    }

    /**
     * Se il modello ha dato come produttore solo la forma societaria ("Azienda Agricola", "Coop."),
     * si usa il produttore completo di [other] quando lo contiene o la estende.
     */
    private fun LabelGuess.completedWith(other: LabelGuess): LabelGuess {
        if (!isBareLegalForm(producer)) return this
        val candidate = other.producer.trim()
        if (candidate.isBlank() || isBareLegalForm(candidate)) return this
        return copy(producer = candidate)
    }

    /** La denominazione dell'OCR viene dal dizionario o da una sigla letta: è più affidabile di quella del modello. */
    private fun LabelGuess.withDenominationFrom(ocr: LabelGuess): LabelGuess {
        if (ocr.denomination.isBlank()) return this
        return copy(
            denomination = ocr.denomination,
            region = region.ifBlank { ocr.region },
            country = country.ifBlank { ocr.country },
        )
    }

    internal companion object {
        private const val TAG = "ChevinoAI"
        private val CLASS_SUFFIX = Regex("\\b(DOCG|DOCa|DOC|IGT|IGP|DOP|AOC|AOP|DO|AVA)\\b")

        private val bareLegalForm = Regex(
            "(?:azienda(?: agricola| agraria| vitivinicola)?|az\\.?(?: ?agr(?:icola|aria)?\\.?)?|soc(?:ieta)?\\.? ?agr(?:icola)?\\.?|" +
                "societa agricola|coop(?:erativa)?\\.?(?: agricola)?|cantina sociale|cantina|cantine|tenuta|fattoria|podere|" +
                "chateau|domaine|bodega|consorzio|produttori|viticoltori|winery|estate)",
        )

        fun isBareLegalForm(s: String): Boolean = bareLegalForm.matches(Text.normalize(s).trim().trimEnd('.', ','))

        private val estateWords = setOf("chateau", "domaine", "clos", "maison", "tenuta", "cantina", "cantine", "bodega", "bodegas", "quinta", "weingut", "castello", "fattoria", "podere")
        private val articles = setOf("de", "du", "des", "la", "le", "les", "l", "d", "di", "del", "della")

        /**
         * Errori tipici sulle etichette francesi: produttore = "Château" e nome = "La Fleur Morange",
         * oppure produttore vuoto e nome = "Château Margaux". Il nome della tenuta è il produttore.
         */
        fun fixProducerName(producer: String, name: String): Pair<String, String> {
            val words = Text.normalize(producer).split(' ', '\'').filter { it.isNotBlank() }
            val onlyKeyword = words.isNotEmpty() && words.all { it in estateWords || it in articles } && words.any { it in estateWords }
            if (onlyKeyword && name.isNotBlank()) return "$producer $name".trim() to ""
            val nameFirst = Text.normalize(name).substringBefore(' ')
            if (producer.isBlank() && nameFirst in estateWords) return name to ""
            return producer to name
        }

        /** Solo la classe, senza nome: "Denominazione di Origine Controllata", "AOC"… */
        val GENERIC_DENOMINATION = Regex(
            "(?i)(denominazione di origine (controllata|protetta)( e garantita)?|indicazione geografica tipica|" +
                "appellation( d'origine)? contr[oô]l[ée]e|d\\.?o\\.?c\\.?g?\\.?|i\\.?g\\.?t\\.?|a\\.?o\\.?c\\.?|vin de france|vino)",
        )
    }
}

/** Lettura delle etichette: contratto usato dalla UI (sostituibile nei test). */
interface WineLabelReader {
    suspend fun aiAvailable(): Boolean

    /**
     * [photos]: la prima è il fronte (etichetta principale), le altre retro/dettagli.
     * [forceAi]: usa il modello AI anche se l'OCR sembra aver funzionato (richiesta esplicita).
     */
    suspend fun recognize(photos: List<Uri>, allowAi: Boolean = true, forceAi: Boolean = false): RecognitionResult

    /** Fa controllare al modello AI una lettura già fatta. null se non disponibile o fallito. */
    suspend fun validate(photos: List<Uri>, proposed: LabelGuess, ocrTexts: List<String>): LabelGuess?
}

/** Riconoscimento con un modello AI locale. */
interface LabelAiFallback {
    /** Bloccante (file e librerie native): chiamarlo fuori dal main. */
    fun isAvailable(): Boolean
    suspend fun recognize(photo: Uri, ocrText: String): LabelGuess?

    /** Controlla e corregge una lettura proposta. */
    suspend fun validate(photo: Uri, proposed: LabelGuess, ocrText: String): LabelGuess? = null
}
