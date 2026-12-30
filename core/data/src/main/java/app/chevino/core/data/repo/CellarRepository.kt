package app.chevino.core.data.repo

import androidx.room.withTransaction
import app.chevino.core.data.ChangeClock
import app.chevino.core.data.db.CellarDao
import app.chevino.core.data.db.CellarEntity
import app.chevino.core.data.db.CellarMemberEntity
import app.chevino.core.data.db.CellarMovementEntity
import app.chevino.core.data.db.ChevinoDatabase
import app.chevino.core.data.db.RackEntity
import app.chevino.core.data.db.toDomain
import app.chevino.core.domain.CellarRepository
import app.chevino.core.domain.IdentityRepository
import app.chevino.core.model.Bottles
import app.chevino.core.model.Cellar
import app.chevino.core.model.CellarError
import app.chevino.core.model.CellarId
import app.chevino.core.model.CellarLayout
import app.chevino.core.model.CellarMember
import app.chevino.core.model.Ids
import app.chevino.core.model.MovementReason
import app.chevino.core.model.Outcome
import app.chevino.core.model.Price
import app.chevino.core.model.Rack
import app.chevino.core.model.RackId
import app.chevino.core.model.Slot
import app.chevino.core.model.StockItem
import app.chevino.core.model.TastingBottle
import app.chevino.core.model.TastingId
import app.chevino.core.model.TextNorm
import app.chevino.core.model.UserId
import app.chevino.core.model.VintageId
import app.chevino.core.model.VintageStock
import app.chevino.core.model.WineId
import app.chevino.core.model.asFailure
import app.chevino.core.model.asSuccess
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

/** Annulla la transazione in corso con un errore di dominio. */
private class CellarAbort(val error: CellarError) : Exception(null, null, false, false)

@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class CellarRepositoryImpl @Inject constructor(
    private val db: ChevinoDatabase,
    private val dao: CellarDao,
    private val clock: ChangeClock,
    private val identity: IdentityRepository,
) : CellarRepository {

    /** Flusso che dipende dall'utente: si riaggancia quando l'identità cambia (es. dopo un ripristino). */
    private fun <T> forSelf(query: (String) -> Flow<T>): Flow<T> =
        identity.identity.map { it?.userId.orEmpty() }.distinctUntilChanged().flatMapLatest(query)

    override fun observeCellars(): Flow<List<Cellar>> =
        forSelf(dao::observeCellars).map { list -> list.map { it.toDomain() } }

    override fun observeStock(): Flow<List<StockItem>> =
        forSelf(dao::observeStock).map { list -> list.map { it.toDomain() } }

    override fun observeStockForWine(wineId: WineId): Flow<List<VintageStock>> =
        forSelf { dao.observeStockForWine(wineId.value, it) }.map { list -> list.map { it.toDomain() } }

    override fun observeMembers(): Flow<List<CellarMember>> =
        dao.observeAllMembers().map { list -> list.map { it.toDomain() } }

    override fun observeLayouts(): Flow<Map<CellarId, CellarLayout>> = forSelf { self ->
        combine(dao.observeRacks(self), dao.observeSlotStock(self)) { racks, rows ->
            CellarLayout.all(racks.map { it.toDomain() }, rows.map { it.toDomain() })
        }
    }

    private suspend fun layout(cellarId: String): CellarLayout = CellarLayout(
        CellarId(cellarId), dao.racksFor(cellarId).map { it.toDomain() }, dao.slotStock(cellarId).map { it.toDomain() },
    )

    override suspend fun ensureDefaultCellar(defaultName: String) {
        db.withTransaction {
            if (dao.cellars(clock.selfId()).isEmpty()) createCellar(defaultName, shared = false)
        }
    }

    override suspend fun createCellar(name: String, shared: Boolean): Outcome<CellarError, CellarId> {
        val clean = cleanName(name) ?: return CellarError.InvalidName.asFailure()
        val self = clock.selfId()
        val id = Ids.newId()
        db.withTransaction {
            dao.upsert(CellarEntity(id, clean, shared, self, clock.next()))
            dao.upsertMember(CellarMemberEntity(CellarMemberEntity.idFor(id, self), id, self, clock.next()))
        }
        return CellarId(id).asSuccess()
    }

    override suspend fun rename(id: CellarId, name: String): Outcome<CellarError, Unit> {
        val clean = cleanName(name) ?: return CellarError.InvalidName.asFailure()
        val c = dao.get(id.value) ?: return CellarError.NotFound.asFailure()
        if (c.name != clean) dao.upsert(c.copy(name = clean, updatedAt = clock.next()))
        return Outcome.success()
    }

    override suspend fun delete(id: CellarId) {
        val c = dao.get(id.value) ?: return
        dao.upsert(c.copy(deleted = true, updatedAt = clock.next()))
    }

    override suspend fun setShared(id: CellarId, shared: Boolean): Outcome<CellarError, Unit> = atomic {
        val c = dao.get(id.value)?.takeIf { !it.deleted } ?: fail(CellarError.NotFound)
        if (c.shared == shared) return@atomic
        val self = clock.selfId()
        if (!shared && dao.otherMembers(id.value, self) > 0) fail(CellarError.HasMembers)
        // Una cantina personale è di chi la tiene: senza, un ripristino da backup la scarterebbe.
        dao.upsert(c.copy(shared = shared, createdBy = if (shared) c.createdBy else self, updatedAt = clock.next()))
        // Condivisa si vede solo da membri.
        setMember(id, UserId(self), true)
    }

    override suspend fun setMember(cellarId: CellarId, userId: UserId, member: Boolean) {
        val id = CellarMemberEntity.idFor(cellarId.value, userId.value)
        val existing = dao.getMember(id)
        if (existing != null && existing.deleted == !member) return
        dao.upsertMember(CellarMemberEntity(id, cellarId.value, userId.value, clock.next(), deleted = !member))
    }

    override suspend fun tastingBottle(tastingId: TastingId): TastingBottle? =
        dao.movementForTasting(tastingId.value)?.let { TastingBottle(CellarId(it.cellarId), VintageId(it.vintageId)) }

    override suspend fun setTastingBottle(
        tastingId: TastingId,
        vintageId: VintageId,
        cellarId: CellarId?,
        date: LocalDate,
    ): Outcome<CellarError, Unit> = atomic {
        val current = dao.movementForTasting(tastingId.value)
        if (current != null && current.cellarId == cellarId?.value && current.vintageId == vintageId.value) {
            if (current.date != date.toEpochDay()) {
                dao.upsertMovement(current.copy(date = date.toEpochDay(), updatedAt = clock.next()))
            }
            return@atomic
        }
        current?.let { dao.upsertMovement(it.copy(deleted = true, updatedAt = clock.next())) }
        if (cellarId != null) takeOne(cellarId.value, vintageId.value, MovementReason.BEVUTA, date, tastingId = tastingId.value)
    }

    // --- Portabottiglie ---

    override suspend fun createRack(cellarId: CellarId, name: String, rows: Int, cols: Int): Outcome<CellarError, RackId> {
        val clean = cleanName(name) ?: return CellarError.InvalidName.asFailure()
        if (rows !in Rack.SIDES || cols !in Rack.SIDES) return CellarError.InvalidSize.asFailure()
        val id = Ids.newId()
        db.withTransaction {
            val position = (dao.racksFor(cellarId.value).maxOfOrNull { it.position } ?: -1) + 1
            dao.upsertRack(RackEntity(id, cellarId.value, clean, rows, cols, position, clock.selfId(), clock.next()))
        }
        return RackId(id).asSuccess()
    }

    override suspend fun updateRack(id: RackId, name: String, rows: Int, cols: Int): Outcome<CellarError, Unit> {
        val clean = cleanName(name) ?: return CellarError.InvalidName.asFailure()
        if (rows !in Rack.SIDES || cols !in Rack.SIDES) return CellarError.InvalidSize.asFailure()
        return atomic {
            val r = dao.getRack(id.value) ?: fail(CellarError.NotFound)
            val (minRows, minCols) = layout(r.cellarId).minSize(id)
            if (rows < minRows || cols < minCols) fail(CellarError.RackTooSmall)
            if (r.name != clean || r.rows != rows || r.cols != cols) {
                dao.upsertRack(r.copy(name = clean, rows = rows, cols = cols, updatedAt = clock.next()))
            }
        }
    }

    override suspend fun deleteRack(id: RackId) {
        val r = dao.getRack(id.value) ?: return
        dao.upsertRack(r.copy(deleted = true, updatedAt = clock.next()))
    }

    override suspend fun addBottles(
        cellarId: CellarId,
        vintageId: VintageId,
        slots: List<Slot>,
        unplaced: Int,
        reason: MovementReason,
        price: Price?,
        date: LocalDate,
    ): Outcome<CellarError, Unit> {
        if (unplaced < 0 || slots.size + unplaced !in 1..Bottles.MAX_ADD || slots.toSet().size != slots.size) {
            return CellarError.InvalidSize.asFailure()
        }
        return atomic {
            val layout = layout(cellarId.value)
            if (slots.any { !layout.isFree(it) }) fail(CellarError.SlotTaken)
            for (s in slots) insert(cellarId.value, vintageId.value, +1, reason, date, slot = s, price = price)
            if (unplaced > 0) insert(cellarId.value, vintageId.value, unplaced, reason, date, price = price)
        }
    }

    override suspend fun removeOne(
        cellarId: CellarId,
        vintageId: VintageId,
        reason: MovementReason,
        date: LocalDate,
    ): Outcome<CellarError, Unit> = atomic { takeOne(cellarId.value, vintageId.value, reason, date) }

    override suspend fun placeBottle(cellarId: CellarId, vintageId: VintageId, to: Slot): Outcome<CellarError, Unit> = atomic {
        val layout = layout(cellarId.value)
        if ((layout.unplaced[vintageId] ?: 0) < 1) fail(CellarError.NotEnoughBottles)
        if (!layout.isFree(to)) fail(CellarError.SlotTaken)
        relocate(cellarId.value, vintageId.value, from = null, to = to)
    }

    override suspend fun moveBottle(cellarId: CellarId, vintageId: VintageId, from: Slot, to: Slot?): Outcome<CellarError, Unit> {
        if (from == to) return Outcome.success()
        return atomic {
            val layout = layout(cellarId.value)
            if (layout.occupants[from].orEmpty().none { it.vintageId == vintageId }) fail(CellarError.NotEnoughBottles)
            if (to != null && !layout.isFree(to)) fail(CellarError.SlotTaken)
            relocate(cellarId.value, vintageId.value, from, to)
        }
    }

    /**
     * Toglie una bottiglia scegliendo da sola quale: prima una senza posizione, poi quella collocata
     * più di recente (la sua casella si libera). Da chiamare dentro [atomic].
     */
    private suspend fun takeOne(cellarId: String, vintageId: String, reason: MovementReason, date: LocalDate, tastingId: String? = null) {
        if (dao.quantity(cellarId, vintageId) < 1) fail(CellarError.NotEnoughBottles)
        val layout = layout(cellarId)
        val vid = VintageId(vintageId)
        val slot = if ((layout.unplaced[vid] ?: 0) > 0) null else layout.slotsOf(vid).firstOrNull()
        insert(cellarId, vintageId, -1, reason, date, slot = slot, tastingId = tastingId)
    }

    /**
     * Spostamento = un -1 nella posizione di partenza e un +1 in quella d'arrivo, con motivo ALTRO:
     * la giacenza non cambia e i telefoni con versioni precedenti dell'app lo leggono senza problemi.
     */
    private suspend fun relocate(cellarId: String, vintageId: String, from: Slot?, to: Slot?) {
        val today = LocalDate.now()
        insert(cellarId, vintageId, -1, MovementReason.ALTRO, today, slot = from, note = NOTE_MOVE)
        insert(cellarId, vintageId, +1, MovementReason.ALTRO, today, slot = to, note = NOTE_MOVE)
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
        price: Price? = null,
    ) {
        dao.upsertMovement(
            CellarMovementEntity(
                id = Ids.newId(), cellarId = cellarId, vintageId = vintageId, delta = delta, reason = reason,
                date = date.toEpochDay(), authorId = clock.selfId(), note = note, tastingId = tastingId,
                updatedAt = clock.next(), unitPriceCents = price?.cents,
                rackId = slot?.rackId?.value, slotRow = slot?.row, slotCol = slot?.col,
            ),
        )
    }

    /** Esegue [block] in transazione; [fail] la annulla e restituisce l'errore. */
    private suspend fun atomic(block: suspend () -> Unit): Outcome<CellarError, Unit> = try {
        db.withTransaction { block() }
        Outcome.success()
    } catch (a: CellarAbort) {
        a.error.asFailure()
    }

    private fun fail(error: CellarError): Nothing = throw CellarAbort(error)

    private fun cleanName(name: String): String? = TextNorm.collapseSpaces(name).take(Cellar.MAX_NAME).takeIf { it.isNotEmpty() }

    companion object {
        /** Nota dei movimenti che spostano una bottiglia (coppia -1 / +1). */
        const val NOTE_MOVE = "spostamento"
    }
}
