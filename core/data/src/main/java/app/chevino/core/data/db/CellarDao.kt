package app.chevino.core.data.db

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Query
import androidx.room.Upsert
import app.chevino.core.model.WineColor
import kotlinx.coroutines.flow.Flow

/** Giacenza di un'annata in una cantina, con i dati del vino per la lista. */
data class StockRow(
    val cellarId: String,
    val vintageId: String,
    val quantity: Int,
    val year: Int?,
    @Embedded(prefix = "w_") val wine: WineEntity,
    val coverSha: String?,
)

data class VintageCellarStock(val vintageId: String, val cellarId: String, val quantity: Int)

/**
 * Bottiglie di un'annata in una casella di portabottiglie (o senza casella: [rackId] null), con i
 * dati del vino per disegnare la griglia. [lastAt]: HLC dell'ultimo movimento del gruppo.
 */
data class SlotStockRow(
    val cellarId: String,
    val vintageId: String,
    val rackId: String?,
    val slotRow: Int?,
    val slotCol: Int?,
    val quantity: Int,
    val lastAt: String,
    val wineId: String,
    val producer: String,
    val name: String,
    val color: WineColor?,
    val year: Int?,
)

data class MemberWithName(val cellarId: String, val userId: String, val displayName: String?, val isSelf: Boolean?)

private const val SLOT_STOCK = """
    SELECT m.cellarId, m.vintageId, m.rackId, m.slotRow, m.slotCol, SUM(m.delta) AS quantity,
        MAX(m.updatedAt) AS lastAt, w.id AS wineId, w.producer, w.name, w.type AS color, v.year
    FROM cellar_movements m
    JOIN vintages v ON v.id = m.vintageId AND v.deleted = 0
    JOIN wines w ON w.id = v.wineId AND w.deleted = 0
    WHERE m.deleted = 0"""

private const val SLOT_GROUP = " GROUP BY m.cellarId, m.vintageId, m.rackId, m.slotRow, m.slotCol"

/** Cantine visibili: personali, o condivise di cui l'utente è ancora membro. */
private const val VISIBLE = """(c.shared = 0 OR EXISTS (SELECT 1 FROM cellar_members cm
    WHERE cm.cellarId = c.id AND cm.userId = :selfId AND cm.deleted = 0))"""

private const val VISIBLE_CELLARS = "SELECT * FROM cellars c WHERE c.deleted = 0 AND $VISIBLE ORDER BY c.shared, c.name COLLATE NOCASE"

@Dao
interface CellarDao {
    @Query(VISIBLE_CELLARS)
    fun observeCellars(selfId: String): Flow<List<CellarEntity>>

    @Query(VISIBLE_CELLARS)
    suspend fun cellars(selfId: String): List<CellarEntity>

    @Query("SELECT * FROM cellars WHERE id = :id") suspend fun get(id: String): CellarEntity?
    @Upsert suspend fun upsert(cellar: CellarEntity)

    @Query(
        """
        SELECT m.cellarId, m.userId, u.displayName, u.isSelf FROM cellar_members m
        LEFT JOIN users u ON u.id = m.userId
        WHERE m.deleted = 0
        ORDER BY u.isSelf DESC, u.displayName COLLATE NOCASE
        """,
    )
    fun observeAllMembers(): Flow<List<MemberWithName>>

    @Query("SELECT * FROM cellar_members WHERE id = :id") suspend fun getMember(id: String): CellarMemberEntity?

    @Query("SELECT COUNT(*) FROM cellar_members WHERE cellarId = :cellarId AND userId != :selfId AND deleted = 0")
    suspend fun otherMembers(cellarId: String, selfId: String): Int

    @Upsert suspend fun upsertMember(member: CellarMemberEntity)

    @Query(
        """
        SELECT s.cellarId, s.vintageId, s.quantity, v.year,
            w.id AS w_id, w.producer AS w_producer, w.name AS w_name, w.denomination AS w_denomination,
            w.region AS w_region, w.country AS w_country, w.type AS w_type, w.style AS w_style, w.grapes AS w_grapes,
            w.notes AS w_notes, w.mergedInto AS w_mergedInto, w.createdBy AS w_createdBy,
            w.updatedAt AS w_updatedAt, w.deleted AS w_deleted,
            COALESCE(
                (SELECT p.sha256 FROM photos p WHERE p.vintageId = s.vintageId AND p.deleted = 0
                    AND p.kind = 'ETICHETTA' ORDER BY p.updatedAt DESC LIMIT 1),
                (SELECT p.sha256 FROM photos p WHERE p.vintageId = s.vintageId AND p.deleted = 0
                    ORDER BY p.updatedAt DESC LIMIT 1),
                (SELECT p.sha256 FROM photos p WHERE p.wineId = w.id AND p.deleted = 0
                    ORDER BY p.updatedAt DESC LIMIT 1)
            ) AS coverSha
        FROM (
            SELECT cellarId, vintageId, SUM(delta) AS quantity FROM cellar_movements
            WHERE deleted = 0 GROUP BY cellarId, vintageId HAVING SUM(delta) > 0
        ) s
        JOIN cellars c ON c.id = s.cellarId AND c.deleted = 0 AND $VISIBLE
        JOIN vintages v ON v.id = s.vintageId AND v.deleted = 0
        JOIN wines w ON w.id = v.wineId AND w.deleted = 0
        ORDER BY w.producer COLLATE NOCASE, w.name COLLATE NOCASE, v.year
        """,
    )
    fun observeStock(selfId: String): Flow<List<StockRow>>

    /** Bottiglie di ogni annata di un vino, per cantina (solo cantine non eliminate). */
    @Query(
        """
        SELECT m.vintageId, m.cellarId, SUM(m.delta) AS quantity FROM cellar_movements m
        JOIN vintages v ON v.id = m.vintageId
        JOIN cellars c ON c.id = m.cellarId AND c.deleted = 0 AND $VISIBLE
        WHERE v.wineId = :wineId AND m.deleted = 0
        GROUP BY m.vintageId, m.cellarId
        """,
    )
    fun observeStockForWine(wineId: String, selfId: String): Flow<List<VintageCellarStock>>

    @Query("SELECT COALESCE(SUM(delta), 0) FROM cellar_movements WHERE cellarId = :cellarId AND vintageId = :vintageId AND deleted = 0")
    suspend fun quantity(cellarId: String, vintageId: String): Int

    @Query("SELECT * FROM cellar_movements WHERE tastingId = :tastingId AND deleted = 0 LIMIT 1")
    suspend fun movementForTasting(tastingId: String): CellarMovementEntity?

    @Upsert suspend fun upsertMovement(movement: CellarMovementEntity)

    @Query(
        """
        SELECT COALESCE(SUM(m.delta), 0) FROM cellar_movements m
        JOIN vintages v ON v.id = m.vintageId AND v.deleted = 0
        JOIN cellars c ON c.id = m.cellarId AND c.deleted = 0 AND $VISIBLE
        WHERE v.wineId = :wineId AND m.deleted = 0
        """,
    )
    suspend fun bottlesForWine(wineId: String, selfId: String): Int

    // --- Portabottiglie ---

    @Query(
        """
        SELECT r.* FROM racks r JOIN cellars c ON c.id = r.cellarId
        WHERE r.deleted = 0 AND c.deleted = 0 AND $VISIBLE
        ORDER BY r.position, r.name COLLATE NOCASE
        """,
    )
    fun observeRacks(selfId: String): Flow<List<RackEntity>>

    @Query("SELECT * FROM racks WHERE cellarId = :cellarId AND deleted = 0 ORDER BY position, name COLLATE NOCASE")
    suspend fun racksFor(cellarId: String): List<RackEntity>

    @Query("SELECT * FROM racks WHERE id = :id") suspend fun getRack(id: String): RackEntity?
    @Upsert suspend fun upsertRack(rack: RackEntity)

    /** Bottiglie per casella delle cantine visibili (gruppi con somma diversa da zero). */
    @Query(
        SLOT_STOCK + """ AND m.cellarId IN (SELECT c.id FROM cellars c WHERE c.deleted = 0 AND $VISIBLE)""" +
            SLOT_GROUP + " HAVING SUM(m.delta) != 0",
    )
    fun observeSlotStock(selfId: String): Flow<List<SlotStockRow>>

    @Query(SLOT_STOCK + " AND m.cellarId = :cellarId" + SLOT_GROUP + " HAVING SUM(m.delta) != 0")
    suspend fun slotStock(cellarId: String): List<SlotStockRow>
}
