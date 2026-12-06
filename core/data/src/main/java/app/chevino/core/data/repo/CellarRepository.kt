package app.chevino.core.data.repo

import androidx.room.withTransaction
import app.chevino.core.data.ChangeClock
import app.chevino.core.data.db.CellarDao
import app.chevino.core.data.db.CellarEntity
import app.chevino.core.data.db.CellarMemberEntity
import app.chevino.core.data.db.CellarMovementEntity
import app.chevino.core.data.db.ChevinoDatabase
import app.chevino.core.data.db.MemberWithName
import app.chevino.core.data.db.StockRow
import app.chevino.core.data.db.VintageCellarStock
import app.chevino.core.model.Ids
import app.chevino.core.model.MovementReason
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

class NotEnoughBottlesException : IllegalStateException("Nessuna bottiglia da togliere in questa cantina")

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

    /**
     * Aggiunge (delta > 0) o toglie (delta < 0) bottiglie. Non si scende sotto zero.
     * [unitPriceCents] e [location] valgono solo per i carichi e si riferiscono a ogni bottiglia del movimento.
     */
    suspend fun move(
        cellarId: String,
        vintageId: String,
        delta: Int,
        reason: MovementReason,
        date: LocalDate = LocalDate.now(),
        note: String = "",
        tastingId: String? = null,
        unitPriceCents: Long? = null,
        location: String? = null,
    ): String {
        require(delta != 0)
        require(unitPriceCents == null || (delta > 0 && unitPriceCents >= 0))
        require(location == null || delta > 0)
        return db.withTransaction {
            if (delta < 0 && dao.quantity(cellarId, vintageId) + delta < 0) throw NotEnoughBottlesException()
            val m = CellarMovementEntity(
                id = Ids.newId(), cellarId = cellarId, vintageId = vintageId, delta = delta, reason = reason,
                date = date.toEpochDay(), authorId = clock.selfId(), note = note.trim(), tastingId = tastingId,
                updatedAt = clock.next(), unitPriceCents = unitPriceCents,
                location = location?.trim()?.take(MAX_LOCATION)?.ifEmpty { null },
            )
            dao.upsertMovement(m)
            m.id
        }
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
            if (cellarId != null) move(cellarId, vintageId, -1, MovementReason.BEVUTA, date, tastingId = tastingId)
        }
    }

    companion object {
        const val MAX_NAME = 40
        const val MAX_LOCATION = 60
        /** Massimo di bottiglie in un solo carico. */
        const val MAX_ADD = 99
    }
}
