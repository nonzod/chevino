package app.chevino.core.data.db

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Query
import androidx.room.Upsert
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

data class CellarStock(val cellarId: String, val quantity: Int)

data class VintageCellarStock(val vintageId: String, val cellarId: String, val quantity: Int)

data class MemberWithName(val cellarId: String, val userId: String, val displayName: String?, val isSelf: Boolean?)

/** Cantine visibili: personali, o condivise di cui l'utente è ancora membro. */
private const val VISIBLE = """(c.shared = 0 OR EXISTS (SELECT 1 FROM cellar_members cm
    WHERE cm.cellarId = c.id AND cm.userId = :selfId AND cm.deleted = 0))"""

@Dao
interface CellarDao {
    @Query("SELECT * FROM cellars c WHERE c.deleted = 0 AND $VISIBLE ORDER BY c.shared, c.name COLLATE NOCASE")
    fun observeCellars(selfId: String): Flow<List<CellarEntity>>

    @Query("SELECT * FROM cellars c WHERE c.deleted = 0 AND $VISIBLE ORDER BY c.shared, c.name COLLATE NOCASE")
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
}
