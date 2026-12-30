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
 * Riconosce il vino dalle foto: OCR + euristiche e poi, se c'è un [LabelAiFallback] disponibile,
 * il modello AI, che corregge la lettura ([AiMerger]).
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
    private val merger by lazy { AiMerger(dictionary, parser) }

    private fun asset(name: String) = context.assets.open(name).bufferedReader().use { it.readText() }

    fun parse(page: OcrPage): LabelGuess = parser.parse(page)

    /** true se il modello AI è installato e attivo. Legge file e librerie native: mai sul main. */
    override suspend fun aiAvailable(): Boolean = withContext(io) { aiFallback.isAvailable() }

    override suspend fun recognize(photos: List<Uri>, allowAi: Boolean): RecognitionResult = withContext(compute) {
        val pages = photos.mapIndexed { i, uri ->
            val page = runCatchingCancellable { ocr.read(uri) }
                .onFailure { Log.w(TAG, "OCR fallito: $uri", it) }
                .getOrDefault(OcrPage(emptyList()))
            // I campi (produttore, annata...) solo sul fronte: il retro ha soprattutto testo legale.
            if (i == 0) withContext(io) { fieldDetector.tag(uri, page) } else page
        }
        val guess = pages.map(parser::parse).reduceOrNull { acc, g -> acc.mergedWith(g) } ?: LabelGuess()
        val texts = pages.map { it.text }

        // La confidenza dell'OCR non dice se la lettura è giusta (un nome storpiato vale come uno esatto):
        // se il modello c'è, si usa sempre.
        if (allowAi && photos.isNotEmpty() && aiAvailable()) {
            val ai = try {
                aiFallback.recognize(photos.first(), texts.firstOrNull().orEmpty())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "riconoscimento AI fallito", e)
                null
            }
            if (ai != null && !ai.isEmpty) {
                // L'AI vince sui campi che trova; l'OCR completa quelli mancanti.
                return@withContext RecognitionResult(merger.merge(ai, guess), texts, RecognitionResult.Source.AI)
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
            aiFallback.validate(photos.first(), proposed, ocrTexts.firstOrNull().orEmpty())?.let { ai ->
                val ocr = ocrTexts.firstOrNull()?.let { parse(OcrPage(it.lines().map { l -> OcrLine(l, 1f) })) } ?: LabelGuess()
                merger.check(ai, proposed, ocr)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "verifica AI fallita", e)
            null
        }
    }

    internal companion object {
        private const val TAG = "ChevinoAI"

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
     * [allowAi]: usa anche il modello AI, se installato (decine di secondi); altrimenti solo l'OCR.
     */
    suspend fun recognize(photos: List<Uri>, allowAi: Boolean = true): RecognitionResult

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
