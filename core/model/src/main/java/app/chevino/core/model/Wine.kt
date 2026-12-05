package app.chevino.core.model

enum class WineType { ROSSO, BIANCO, ROSATO, BOLLICINE, DOLCE, FORTIFICATO }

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

        fun fromStars(stars: Double): Rating =
            Rating(Math.round(stars * 2).toInt().coerceIn(MIN_HALVES, MAX_HALVES))

        /** Media di più voti, arrotondata al mezzo punto più vicino. */
        fun average(ratings: Collection<Rating>): Rating? =
            if (ratings.isEmpty()) null else fromStars(ratings.sumOf { it.halves } / 2.0 / ratings.size)
    }
}

/** Motivo di un movimento di bottiglie in cantina. */
enum class MovementReason { ACQUISTO, REGALO_RICEVUTO, BEVUTA, REGALATA, ALTRO }
