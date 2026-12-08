package app.chevino.core.model

import java.time.LocalDate

/*
 * Modello di dominio: quello che l'app mostra e su cui ragiona. Indipendente da Room e dal formato
 * del sync: i record eliminati (tombstone) e i timestamp HLC restano nel livello dati.
 */

data class User(
    val id: UserId,
    val displayName: String,
    val isSelf: Boolean,
    /** Ultimo sync riuscito con questo amico (epoch millis). */
    val lastSyncAt: Long? = null,
)

data class Wine(
    val id: WineId,
    val producer: String,
    val name: String,
    val denomination: String = "",
    val region: String = "",
    val country: String = "",
    val color: WineColor? = null,
    val style: WineStyle? = null,
    /** Vitigni come li ha scritti l'utente (separati da virgole). */
    val grapes: String = "",
    val notes: String = "",
    val createdBy: UserId,
) {
    val grapeList: List<String> get() = Grapes.split(grapes)

    /** Produttore e nome, senza ripetizioni e senza parti vuote. */
    val title: String get() = listOf(producer, name).filter { it.isNotBlank() }.distinct().joinToString(" ")
}

/** Campi modificabili di un vino (creazione o modifica). */
data class WineDraft(
    val producer: String = "",
    val name: String = "",
    val denomination: String = "",
    val region: String = "",
    val country: String = "",
    /** Obbligatorio nei form (vedi [isComplete]); null solo per i vini senza colore salvati prima. */
    val color: WineColor? = null,
    /** Obbligatoria nei form; i vini nuovi partono da fermo. */
    val style: WineStyle? = WineStyle.FERMO,
    val grapes: String = "",
    val notes: String = "",
) {
    val isValid: Boolean get() = producer.isNotBlank() || name.isNotBlank()

    /** Nome valido, colore e tipologia scelti: quello che chiedono i form. */
    val isComplete: Boolean get() = isValid && color != null && style != null

    fun normalized() = copy(
        producer = TextNorm.collapseSpaces(producer), name = TextNorm.collapseSpaces(name),
        denomination = TextNorm.collapseSpaces(denomination), region = TextNorm.collapseSpaces(region),
        country = TextNorm.collapseSpaces(country), grapes = TextNorm.collapseSpaces(grapes), notes = notes.trim(),
    )

    companion object {
        fun of(w: Wine) = WineDraft(w.producer, w.name, w.denomination, w.region, w.country, w.color, w.style, w.grapes, w.notes)
    }
}

/** Vitigni: testo libero separato da virgole (formato salvato e sincronizzato). */
object Grapes {
    private val SEPARATORS = Regex("[,;/]")

    fun split(text: String): List<String> = text.split(SEPARATORS).map { it.trim() }.filter { it.isNotEmpty() }

    fun join(grapes: List<String>): String = grapes.joinToString(", ")
}

data class Vintage(
    val id: VintageId,
    val wineId: WineId,
    /** null = senza annata (NV). */
    val year: Int?,
) {
    companion object {
        const val MIN_YEAR = 1800
        const val MAX_YEAR = 2100
        val YEARS = MIN_YEAR..MAX_YEAR

        /** Testo digitato in un campo anno: vuoto (= nessuna annata) o un anno valido. */
        fun isValidInput(text: String): Boolean = text.isEmpty() || text.toIntOrNull()?.let { it in YEARS } == true
    }
}

data class Photo(
    val id: PhotoId,
    val wineId: WineId,
    val vintageId: VintageId?,
    val kind: PhotoKind,
    val hash: PhotoHash,
    val width: Int,
    val height: Int,
    val ocrText: String? = null,
)

data class Tasting(
    val id: TastingId,
    val vintageId: VintageId,
    /** Autore della bevuta: solo lui può modificarla. */
    val authorId: UserId,
    val date: LocalDate,
    val rating: Rating,
    val review: String = "",
    val place: String = "",
    val descriptorIds: Set<DescriptorId> = emptySet(),
)

/** Una bevuta con il nome dell'autore e l'anno dell'annata, per le liste. */
data class TastingEntry(val tasting: Tasting, val authorName: String?, val year: Int?)

data class TastingDraft(
    val vintageId: VintageId,
    val date: LocalDate,
    val rating: Rating = Rating.DEFAULT,
    val review: String = "",
    val place: String = "",
    val descriptorIds: Set<DescriptorId> = emptySet(),
)

/** Da quale cantina è stata tolta la bottiglia di una bevuta. */
data class TastingBottle(val cellarId: CellarId, val vintageId: VintageId)

data class Descriptor(
    val id: DescriptorId,
    val kind: DescriptorKind,
    val category: String,
    val labelIt: String,
    val labelEn: String,
    val predefined: Boolean,
) {
    fun label(italian: Boolean): String = if (italian) labelIt else labelEn

    companion object {
        /** Categoria dei descrittori aggiunti dall'utente. */
        const val CUSTOM_CATEGORY = "custom"
        const val MAX_LABEL = 40
    }
}

data class DescriptorCategory(val key: String, val kind: DescriptorKind, val labelIt: String, val labelEn: String) {
    val isCustom: Boolean get() = key == Descriptor.CUSTOM_CATEGORY
    fun label(italian: Boolean): String = if (italian) labelIt else labelEn
}

data class Cellar(
    val id: CellarId,
    val name: String,
    /** false = cantina personale (non esce mai dal telefono); true = condivisa con i membri. */
    val shared: Boolean,
    val createdBy: UserId,
) {
    companion object {
        const val MAX_NAME = 40
    }
}

data class CellarMember(val cellarId: CellarId, val userId: UserId, val displayName: String?, val isSelf: Boolean)

/** Portabottiglie: griglia di [rows] × [cols] caselle, una bottiglia per casella. */
data class Rack(
    val id: RackId,
    val cellarId: CellarId,
    val name: String,
    val rows: Int,
    val cols: Int,
    val position: Int = 0,
) {
    val capacity: Int get() = rows * cols

    companion object {
        /** Righe e colonne massime di un portabottiglie. */
        const val MAX_SIDE = 30
        val SIDES = 1..MAX_SIDE
    }
}

/** Una casella: portabottiglie, riga e colonna (da 0, in alto a sinistra). */
data class Slot(val rackId: RackId, val row: Int, val col: Int)

/** Limiti dei carichi di bottiglie. */
object Bottles {
    /** Massimo di bottiglie in un solo carico. */
    const val MAX_ADD = 99
}

/** Riga della lista vini: il vino più dati aggregati dalle bevute. */
data class WineSummary(
    val wine: Wine,
    val tastingCount: Int,
    val average: RatingAverage?,
    val lastTasted: LocalDate?,
    val cover: PhotoHash?,
)

/** Giacenza di un'annata in una cantina, con i dati del vino per la lista. */
data class StockItem(
    val cellarId: CellarId,
    val vintageId: VintageId,
    val quantity: Int,
    val year: Int?,
    val wine: Wine,
    val cover: PhotoHash?,
)

data class VintageStock(val vintageId: VintageId, val cellarId: CellarId, val quantity: Int)

/**
 * Bottiglie di un'annata in una casella (o senza casella: [slot] null), con i dati del vino per
 * disegnare la griglia. [lastAt]: timestamp ordinabile dell'ultimo movimento del gruppo.
 */
data class SlotStock(
    val cellarId: CellarId,
    val vintageId: VintageId,
    val slot: Slot?,
    val quantity: Int,
    val lastAt: String,
    val wineId: WineId,
    val producer: String,
    val name: String,
    val color: WineColor?,
    val year: Int?,
)

/** Media di più voti, in mezzi punti (non arrotondata): 2.0 = una stella, 10.0 = cinque. */
@JvmInline
value class RatingAverage(val halves: Double) {
    val stars: Double get() = halves / 2

    companion object {
        fun of(ratings: Collection<Rating>): RatingAverage? =
            if (ratings.isEmpty()) null else RatingAverage(ratings.sumOf { it.halves }.toDouble() / ratings.size)
    }
}

/** Prezzo in centesimi di euro, mai negativo. */
@JvmInline
value class Price(val cents: Long) {
    init {
        require(cents >= 0) { "Prezzo negativo: $cents" }
    }

    companion object {
        private val INPUT = Regex("\\d{1,6}([.,]\\d{0,2})?")

        /** "12", "12,5", "12.50" → centesimi; null se il testo non è un prezzo. */
        fun parse(text: String): Price? {
            val t = text.trim()
            if (!INPUT.matches(t)) return null
            val parts = t.replace(',', '.').split('.')
            val euros = parts[0].toLong()
            val cents = parts.getOrNull(1).orEmpty().padEnd(2, '0').ifEmpty { "00" }.toLong()
            return Price(euros * 100 + cents)
        }
    }
}
