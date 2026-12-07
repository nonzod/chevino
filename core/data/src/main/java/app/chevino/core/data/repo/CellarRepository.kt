package app.chevino.core.data.repo

import androidx.room.withTransaction
import app.chevino.core.data.ChangeClock
import app.chevino.core.data.db.CellarDao
import app.chevino.core.data.db.CellarEntity
import app.chevino.core.data.db.CellarMemberEntity
import app.chevino.core.data.db.CellarMovementEntity
import app.chevino.core.data.db.ChevinoDatabase
import app.chevino.core.data.db.MemberWithName
import app.chevino.core.data.db.RackEntity
import app.chevino.core.data.db.StockRow
import app.chevino.core.data.db.VintageCellarStock
import app.chevino.core.model.Ids
import app.chevino.core.model.MovementReason
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

class NotEnoughBottlesException : IllegalStateException("Nessuna bottiglia da togliere in questa cantina")

/** La casella scelta non esiste o è già occupata (magari da un altro telefono, dopo un sync). */
class SlotTakenException : IllegalStateException("Casella occupata o inesistente")

/** Il portabottiglie non può diventare più piccolo delle bottiglie che contiene. */
class RackTooSmallException : IllegalStateException("Ci sono bottiglie fuori dalle nuove dimensioni")

@Singleton
class CellarRepository @Inject constructor(
    private val db: ChevinoDatabase,
    private val dao: CellarDao,
    private val clock: ChangeClock,
) {
    fun observeCellars(): Flow<List<CellarEntity>> = flow { emitAll(dao.observeCellars(clock.selfId())) }
    fun observeStock(): Flow<List<StockRow>> = flow { emitAll(dao.observeStock(clock.selfId())) }
    fun observeStockForWine(wineId: String): Flow<List<VintageCellarStock>> =
        flow { emitAll(dao.observeStockForWine(wineId, clock.selfId())) }
    fun observeAllMembers(): Flow<List<MemberWithName>> = dao.observeAllMembers()
    fun observeRacks(): Flow<List<RackEntity>> = flow { emitAll(dao.observeRacks(clock.selfId())) }

    /** Disposizione delle bottiglie nei portabottiglie, per cantina. */
    fun observeLayouts(): Flow<Map<String, CellarLayout>> = flow {
        val self = clock.selfId()
        emitAll(combine(dao.observeRacks(self), dao.observeSlotStock(self)) { racks, rows -> CellarLayout.all(racks, rows) })
    }

    suspend fun layout(cellarId: String): CellarLayout = CellarLayout(cellarId, dao.racksFor(cellarId), dao.slotStock(cellarId))

    /** Crea la cantina personale al primo avvio, se l'utente non ne ha nessuna. */
    suspend fun ensureDefaultCellar(defaultName: String) {
        if (dao.cellars(clock.selfId()).any { !it.shared }) return
        createCellar(defaultName, shared = false)
    }

    suspend fun createCellar(name: String, shared: Boolean): String {
        val clean = name.trim().take(MAX_NAME)
        require(clean.isNotEmpty())
        val self = clock.selfId()
        val id = Ids.newId()
        db.withTransaction {
            dao.upsert(CellarEntity(id, clean, shared, self, clock.next()))
            dao.upsertMember(CellarMemberEntity(CellarMemberEntity.idFor(id, self), id, self, clock.next()))
        }
        return id
    }

    suspend fun rename(id: String, name: String) {
        val clean = name.trim().take(MAX_NAME)
        require(clean.isNotEmpty())
        val c = dao.get(id) ?: return
        dao.upsert(c.copy(name = clean, updatedAt = clock.next()))
    }

    suspend fun delete(id: String) {
        val c = dao.get(id) ?: return
        dao.upsert(c.copy(deleted = true, updatedAt = clock.next()))
    }

    suspend fun setMember(cellarId: String, userId: String, member: Boolean) {
        val id = CellarMemberEntity.idFor(cellarId, userId)
        val existing = dao.getMember(id)
        if (existing != null && existing.deleted == !member) return
        dao.upsertMember(CellarMemberEntity(id, cellarId, userId, clock.next(), deleted = !member))
    }

    suspend fun movementForTasting(tastingId: String): CellarMovementEntity? = dao.movementForTasting(tastingId)

    /**
     * Allinea il movimento "bottiglia bevuta" di una bevuta: [cellarId] null = nessuna bottiglia tolta.
     * Se la cantina cambia, il vecchio movimento viene annullato e ne nasce uno nuovo.
     */
    suspend fun setTastingBottle(tastingId: String, vintageId: String, cellarId: String?, date: LocalDate) {
        db.withTransaction {
            val current = dao.movementForTasting(tastingId)
            if (current != null && current.cellarId == cellarId && current.vintageId == vintageId) {
                if (current.date != date.toEpochDay()) {
                    dao.upsertMovement(current.copy(date = date.toEpochDay(), updatedAt = clock.next()))
                }
                return@withTransaction
            }
            current?.let { dao.upsertMovement(it.copy(deleted = true, updatedAt = clock.next())) }
            if (cellarId != null) removeOne(cellarId, vintageId, MovementReason.BEVUTA, date, tastingId = tastingId)
        }
    }

    // --- Portabottiglie ---

    suspend fun createRack(cellarId: String, name: String, rows: Int, cols: Int): String {
        val clean = name.trim().take(MAX_NAME)
        require(clean.isNotEmpty() && rows in 1..MAX_RACK_SIDE && cols in 1..MAX_RACK_SIDE)
        val id = Ids.newId()
        db.withTransaction {
            val position = (dao.racksFor(cellarId).maxOfOrNull { it.position } ?: -1) + 1
            dao.upsertRack(RackEntity(id, cellarId, clean, rows, cols, position, clock.selfId(), clock.next()))
        }
        return id
    }

    /** Rinomina e ridimensiona. Non si può restringere oltre le bottiglie collocate: [RackTooSmallException]. */
    suspend fun updateRack(id: String, name: String, rows: Int, cols: Int) {
        val clean = name.trim().take(MAX_NAME)
        require(clean.isNotEmpty() && rows in 1..MAX_RACK_SIDE && cols in 1..MAX_RACK_SIDE)
        db.withTransaction {
            val r = dao.getRack(id) ?: return@withTransaction
            val (minRows, minCols) = layout(r.cellarId).minSize(id)
            if (rows < minRows || cols < minCols) throw RackTooSmallException()
            if (r.name == clean && r.rows == rows && r.cols == cols) return@withTransaction
            dao.upsertRack(r.copy(name = clean, rows = rows, cols = cols, updatedAt = clock.next()))
        }
    }

    /** Le bottiglie che conteneva restano in cantina, senza posizione. */
    suspend fun deleteRack(id: String) {
        val r = dao.getRack(id) ?: return
        dao.upsertRack(r.copy(deleted = true, updatedAt = clock.next()))
    }

    /**
     * Carica bottiglie: una per ciascuna casella di [slots] (devono essere libere e distinte) più
     * [unplaced] senza posizione. Tutto in una transazione: se una casella è occupata non si carica nulla.
     */
    suspend fun addBottles(
        cellarId: String,
        vintageId: String,
        slots: List<Slot>,
        unplaced: Int,
        reason: MovementReason = MovementReason.ACQUISTO,
        unitPriceCents: Long? = null,
        date: LocalDate = LocalDate.now(),
    ) {
        require(unplaced >= 0 && slots.size + unplaced in 1..MAX_ADD)
        require(slots.toSet().size == slots.size)
        require(unitPriceCents == null || unitPriceCents >= 0)
        db.withTransaction {
            val layout = layout(cellarId)
            if (slots.any { !layout.isFree(it) }) throw SlotTakenException()
            for (s in slots) {
                insert(cellarId, vintageId, +1, reason, date, slot = s, unitPriceCents = unitPriceCents)
            }
            if (unplaced > 0) insert(cellarId, vintageId, unplaced, reason, date, unitPriceCents = unitPriceCents)
        }
    }

    /**
     * Toglie una bottiglia di un'annata, scegliendo da sola quale: prima una senza posizione, poi
     * quella collocata più di recente (la sua casella si libera). Restituisce l'id del movimento.
     */
    suspend fun removeOne(
        cellarId: String,
        vintageId: String,
        reason: MovementReason,
        date: LocalDate = LocalDate.now(),
        tastingId: String? = null,
    ): String = db.withTransaction {
        if (dao.quantity(cellarId, vintageId) < 1) throw NotEnoughBottlesException()
        val layout = layout(cellarId)
        val slot = if ((layout.unplaced[vintageId] ?: 0) > 0) null else layout.slotsOf(vintageId).firstOrNull()
        insert(cellarId, vintageId, -1, reason, date, slot = slot, tastingId = tastingId)
    }

    /** Mette in [to] (libera) una bottiglia di [vintageId] ancora senza posizione. */
    suspend fun placeBottle(cellarId: String, vintageId: String, to: Slot) {
        db.withTransaction {
            val layout = layout(cellarId)
            if ((layout.unplaced[vintageId] ?: 0) < 1) throw NotEnoughBottlesException()
            if (!layout.isFree(to)) throw SlotTakenException()
            relocate(cellarId, vintageId, from = null, to = to)
        }
    }

    /** Sposta la bottiglia di [vintageId] da [from] a [to] (libera); [to] null = la toglie dalla griglia. */
    suspend fun moveBottle(cellarId: String, vintageId: String, from: Slot, to: Slot?) {
        if (from == to) return
        db.withTransaction {
            val layout = layout(cellarId)
            if (layout.occupants[from].orEmpty().none { it.vintageId == vintageId }) throw NotEnoughBottlesException()
            if (to != null && !layout.isFree(to)) throw SlotTakenException()
            relocate(cellarId, vintageId, from, to)
        }
    }

    /**
     * Spostamento = un -1 nella posizione di partenza e un +1 in quella d'arrivo, con motivo ALTRO:
     * la giacenza non cambia e i telefoni con versioni precedenti dell'app lo leggono senza problemi.
     */
    private suspend fun relocate(cellarId: String, vintageId: String, from: Slot?, to: Slot?) {
        insert(cellarId, vintageId, -1, MovementReason.ALTRO, LocalDate.now(), slot = from, note = NOTE_MOVE)
        insert(cellarId, vintageId, +1, MovementReason.ALTRO, LocalDate.now(), slot = to, note = NOTE_MOVE)
    }

    private suspend fun insert(
        cellarId: String,
        vintageId: String,
        delta: Int,
        reason: MovementReason,
        date: LocalDate,
        slot: Slot? = null,
        note: String = "",
        tastingId: String? = null,
        unitPriceCents: Long? = null,
    ): String {
        val m = CellarMovementEntity(
            id = Ids.newId(), cellarId = cellarId, vintageId = vintageId, delta = delta, reason = reason,
            date = date.toEpochDay(), authorId = clock.selfId(), note = note, tastingId = tastingId,
            updatedAt = clock.next(), unitPriceCents = unitPriceCents,
            rackId = slot?.rackId, slotRow = slot?.row, slotCol = slot?.col,
        )
        dao.upsertMovement(m)
        return m.id
    }

    companion object {
        /** Nota dei movimenti che spostano una bottiglia (coppia -1 / +1). */
        const val NOTE_MOVE = "spostamento"
        /** Righe e colonne massime di un portabottiglie. */
        const val MAX_RACK_SIDE = 30
        const val MAX_NAME = 40
        /** Massimo di bottiglie in un solo carico. */
        const val MAX_ADD = 99
    }
}
