package app.chevino.core.data.repo

import app.chevino.core.data.db.RackEntity
import app.chevino.core.data.db.SlotStockRow

/** Una casella: portabottiglie, riga e colonna (da 0, in alto a sinistra). */
data class Slot(val rackId: String, val row: Int, val col: Int)

/**
 * Dove stanno le bottiglie di una cantina, ricavato dai movimenti.
 *
 * Una bottiglia è "collocata" se la sua casella esiste ancora: portabottiglie non eliminato e
 * casella dentro le sue dimensioni. Le altre (caricate senza casella, o rimaste in un portabottiglie
 * eliminato o ristretto da un altro telefono) sono "senza posizione". Il totale per annata resta la
 * somma di tutti i movimenti, come nel resto dell'app.
 */
class CellarLayout(val cellarId: String, racks: List<RackEntity>, rows: List<SlotStockRow>) {
    val racks: List<RackEntity> = racks.filter { it.cellarId == cellarId && !it.deleted }
    private val racksById = this.racks.associateBy { it.id }

    /** Bottiglie in ogni casella occupata. Più di una = conflitto (due telefoni sulla stessa casella). */
    val occupants: Map<Slot, List<SlotStockRow>>

    /** Bottiglie senza posizione per annata (solo valori > 0). */
    val unplaced: Map<String, Int>

    /** Bottiglie per annata. */
    val totals: Map<String, Int>

    /** Una riga qualsiasi per annata: dati del vino da mostrare. */
    val vintageInfo: Map<String, SlotStockRow>

    init {
        val mine = rows.filter { it.cellarId == cellarId }
        val occ = LinkedHashMap<Slot, MutableList<SlotStockRow>>()
        val placed = HashMap<String, Int>()
        for (r in mine) {
            val slot = r.slot() ?: continue
            if (r.quantity <= 0 || !inBounds(slot)) continue
            occ.getOrPut(slot) { mutableListOf() } += r
            placed.merge(r.vintageId, r.quantity, Int::plus)
        }
        occupants = occ
        totals = mine.groupBy { it.vintageId }.mapValues { (_, l) -> l.sumOf { it.quantity } }.filterValues { it > 0 }
        unplaced = totals.mapValues { (v, total) -> total - (placed[v] ?: 0) }.filterValues { it > 0 }
        vintageInfo = mine.associateBy { it.vintageId }
    }

    val unplacedTotal: Int get() = unplaced.values.sum()

    fun rack(id: String): RackEntity? = racksById[id]

    fun inBounds(slot: Slot): Boolean {
        val r = racksById[slot.rackId] ?: return false
        return slot.row in 0 until r.rows && slot.col in 0 until r.cols
    }

    fun isFree(slot: Slot): Boolean = inBounds(slot) && occupants[slot].isNullOrEmpty()

    fun isConflict(slot: Slot): Boolean = (occupants[slot]?.sumOf { it.quantity } ?: 0) > 1

    fun freeSlots(rackId: String): Int {
        val r = racksById[rackId] ?: return 0
        return r.rows * r.cols - occupants.keys.count { it.rackId == rackId }
    }

    /** Caselle occupate da un'annata, la più recente per prima. */
    fun slotsOf(vintageId: String): List<Slot> = occupants.entries
        .filter { (_, l) -> l.any { it.vintageId == vintageId } }
        .sortedByDescending { (_, l) -> l.filter { it.vintageId == vintageId }.maxOf { it.lastAt } }
        .map { it.key }

    /** Righe e colonne minime per non lasciare fuori bottiglie collocate in [rackId]. */
    fun minSize(rackId: String): Pair<Int, Int> {
        val used = occupants.keys.filter { it.rackId == rackId }
        return (used.maxOfOrNull { it.row + 1 } ?: 1) to (used.maxOfOrNull { it.col + 1 } ?: 1)
    }

    companion object {
        /** Una disposizione per ogni cantina che compare nei portabottiglie o nelle giacenze. */
        fun all(racks: List<RackEntity>, rows: List<SlotStockRow>): Map<String, CellarLayout> {
            val racksBy = racks.groupBy { it.cellarId }
            val rowsBy = rows.groupBy { it.cellarId }
            return (racksBy.keys + rowsBy.keys).associateWith { id ->
                CellarLayout(id, racksBy[id].orEmpty(), rowsBy[id].orEmpty())
            }
        }
    }
}

internal fun SlotStockRow.slot(): Slot? =
    if (rackId != null && slotRow != null && slotCol != null) Slot(rackId, slotRow, slotCol) else null

