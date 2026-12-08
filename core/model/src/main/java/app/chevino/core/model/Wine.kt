package app.chevino.core.model

/** Colore del vino. [key]: nome inglese stabile, usato dal modello AI e negli esempi di addestramento. */
enum class WineColor(val key: String) {
    BIANCO("white"), ROSATO("rose"), ROSSO("red");

    companion object {
        /** Da chiave inglese o nome italiano (risposte del modello AI). */
        fun fromKey(s: String?): WineColor? = when (s?.lowercase()?.trim()) {
            "white", "bianco" -> BIANCO
            "rose", "rosé", "rosato", "pink" -> ROSATO
            "red", "rosso" -> ROSSO
            else -> null
        }
    }
}

/** Tipologia (effervescenza) del vino. [key] come per [WineColor]. */
enum class WineStyle(val key: String) {
    FERMO("still"), FRIZZANTE("frizzante"), SPUMANTE("sparkling");

    val sparkling: Boolean get() = this != FERMO

    companion object {
        fun fromKey(s: String?): WineStyle? = when (s?.lowercase()?.trim()) {
            "still", "fermo", "tranquillo" -> FERMO
            "frizzante", "semi-sparkling", "petillant", "pétillant" -> FRIZZANTE
            "sparkling", "spumante", "bollicine" -> SPUMANTE
            else -> null
        }
    }
}

/**
 * Il vecchio tipo unico (fino al DB v4 e al formato di sync 1), mescolava colore e tipologia.
 * Restituisce colore e tipologia corrispondenti: le bollicine diventano spumante bianco, i dolci
 * bianchi fermi, i fortificati rossi fermi.
 */
object LegacyWineType {
    fun split(type: String?): Pair<WineColor?, WineStyle?> = when (type) {
        "ROSSO" -> WineColor.ROSSO to WineStyle.FERMO
        "BIANCO" -> WineColor.BIANCO to WineStyle.FERMO
        "ROSATO" -> WineColor.ROSATO to WineStyle.FERMO
        "BOLLICINE" -> WineColor.BIANCO to WineStyle.SPUMANTE
        "DOLCE" -> WineColor.BIANCO to WineStyle.FERMO
        "FORTIFICATO" -> WineColor.ROSSO to WineStyle.FERMO
        else -> null to null
    }
}

enum class PhotoKind { ETICHETTA, RETRO, BOTTIGLIA }

enum class DescriptorKind { ODORE, SAPORE }

/**
 * Voto da 1 a 5 con mezzi punti, salvato come numero di mezzi punti (2..10)
 * per evitare problemi di arrotondamento con i Double.
 */
@JvmInline
value class Rating(val halves: Int) {
    init {
        require(halves in MIN_HALVES..MAX_HALVES) { "Voto fuori range: $halves" }
    }

    val stars: Double get() = halves / 2.0

    /** Stelle piene (0..5) e se c'è una mezza stella. */
    val fullStars: Int get() = halves / 2
    val hasHalf: Boolean get() = halves % 2 == 1

    /** "3,5" in italiano, "3.5" in inglese: formattato da chi mostra. */
    override fun toString(): String = if (hasHalf) "$fullStars.5" else "$fullStars"

    companion object {
        const val MIN_HALVES = 2
        const val MAX_HALVES = 10

        /** Voto proposto per una bevuta nuova: tre stelle. */
        val DEFAULT = Rating(6)

        /** Voto da un valore salvato o ricevuto: fuori range viene riportato nei limiti. */
        fun ofHalvesClamped(halves: Int): Rating = Rating(halves.coerceIn(MIN_HALVES, MAX_HALVES))

        fun fromStars(stars: Double): Rating =
            Rating(Math.round(stars * 2).toInt().coerceIn(MIN_HALVES, MAX_HALVES))

        /** Media di più voti, arrotondata al mezzo punto più vicino. */
        fun average(ratings: Collection<Rating>): Rating? =
            if (ratings.isEmpty()) null else fromStars(ratings.sumOf { it.halves } / 2.0 / ratings.size)
    }
}

/** Motivo di un movimento di bottiglie in cantina. */
enum class MovementReason { ACQUISTO, REGALO_RICEVUTO, BEVUTA, REGALATA, ALTRO }
