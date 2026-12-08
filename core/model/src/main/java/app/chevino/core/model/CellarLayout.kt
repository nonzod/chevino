package app.chevino.core.model

/**
 * Dove stanno le bottiglie di una cantina, ricavato dai movimenti.
 *
 * Una bottiglia è "collocata" se la sua casella esiste ancora: portabottiglie non eliminato e
 * casella dentro le sue dimensioni. Le altre (caricate senza casella, o rimaste in un portabottiglie
 * eliminato o ristretto da un altro telefono) sono "senza posizione". Il totale per annata resta la
 * somma di tutti i movimenti, come nel resto dell'app.
 */
class CellarLayout(val cellarId: CellarId, racks: List<Rack>, rows: List<SlotStock>) {
    val racks: List<Rack> = racks.filter { it.cellarId == cellarId }
    private val racksById = this.racks.associateBy { it.id }

    /** Bottiglie in ogni casella occupata. Più di una = conflitto (due telefoni sulla stessa casella). */
    val occupants: Map<Slot, List<SlotStock>>

    /** Bottiglie senza posizione per annata (solo valori > 0). */
    val unplaced: Map<VintageId, Int>

    /** Bottiglie per annata. */
    val totals: Map<VintageId, Int>

    /** Una riga qualsiasi per annata: dati del vino da mostrare. */
    val vintageInfo: Map<VintageId, SlotStock>

    init {
        val mine = rows.filter { it.cellarId == cellarId }
        val occ = LinkedHashMap<Slot, MutableList<SlotStock>>()
        val placed = HashMap<VintageId, Int>()
        for (r in mine) {
            val slot = r.slot ?: continue
            if (r.quantity <= 0 || !inBounds(slot)) continue
            occ.getOrPut(slot) { mutableListOf() } += r
            placed.merge(r.vintageId, r.quantity, Int::plus)
        }
        occupants = occ
        totals = mine.groupBy { it.vintageId }.mapValues { (_, l) -> l.sumOf { it.quantity } }.filterValues { it > 0 }
        unplaced = totals.mapValues { (v, total) -> total - (placed[v] ?: 0) }.filterValues { it > 0 }
        vintageInfo = mine.associateBy { it.vintageId }
    }

    val hasRacks: Boolean get() = racks.isNotEmpty()

    val unplacedTotal: Int get() = unplaced.values.sum()

    fun rack(id: RackId): Rack? = racksById[id]

    fun inBounds(slot: Slot): Boolean {
        val r = racksById[slot.rackId] ?: return false
        return slot.row in 0 until r.rows && slot.col in 0 until r.cols
    }

    fun isFree(slot: Slot): Boolean = inBounds(slot) && occupants[slot].isNullOrEmpty()

    fun isConflict(slot: Slot): Boolean = (occupants[slot]?.sumOf { it.quantity } ?: 0) > 1

    fun freeSlots(rackId: RackId): Int {
        val r = racksById[rackId] ?: return 0
        return r.capacity - occupants.keys.count { it.rackId == rackId }
    }

    /** Caselle occupate da un'annata, la più recente per prima. */
    fun slotsOf(vintageId: VintageId): List<Slot> = occupants.entries
        .filter { (_, l) -> l.any { it.vintageId == vintageId } }
        .sortedByDescending { (_, l) -> l.filter { it.vintageId == vintageId }.maxOf { it.lastAt } }
        .map { it.key }

    /** Righe e colonne minime per non lasciare fuori bottiglie collocate in [rackId]. */
    fun minSize(rackId: RackId): Pair<Int, Int> {
        val used = occupants.keys.filter { it.rackId == rackId }
        return (used.maxOfOrNull { it.row + 1 } ?: 1) to (used.maxOfOrNull { it.col + 1 } ?: 1)
    }

    companion object {
        fun empty(cellarId: CellarId) = CellarLayout(cellarId, emptyList(), emptyList())

        /** Una disposizione per ogni cantina che compare nei portabottiglie o nelle giacenze. */
        fun all(racks: List<Rack>, rows: List<SlotStock>): Map<CellarId, CellarLayout> {
            val racksBy = racks.groupBy { it.cellarId }
            val rowsBy = rows.groupBy { it.cellarId }
            return (racksBy.keys + rowsBy.keys).associateWith { id ->
                CellarLayout(id, racksBy[id].orEmpty(), rowsBy[id].orEmpty())
            }
        }
    }
}
