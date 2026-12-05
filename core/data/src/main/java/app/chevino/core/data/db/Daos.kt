package app.chevino.core.data.db

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/** Riga della lista vini: il vino più dati aggregati dalle bevute. */
data class WineSummary(
    @Embedded val wine: WineEntity,
    val tastingCount: Int,
    /** Media dei voti in mezzi punti (non arrotondata). */
    val avgHalves: Double?,
    val lastTastedDay: Long?,
    val coverSha: String?,
)

/** Foto ridotta ai campi che servono all'indice di ricerca. */
data class PhotoIndexRow(val id: String, val wineId: String, val ocrText: String?, val embedding: ByteArray?)

data class PhotoFileRow(val id: String, val sha256: String)

data class TastingWithContext(
    @Embedded val tasting: TastingEntity,
    val authorName: String?,
    val vintageYear: Int?,
)

private const val SUMMARY_SELECT = """
    SELECT w.*,
        (SELECT COUNT(*) FROM tastings t JOIN vintages v ON t.vintageId = v.id
            WHERE v.wineId = w.id AND t.deleted = 0 AND v.deleted = 0) AS tastingCount,
        (SELECT AVG(t.ratingHalves) FROM tastings t JOIN vintages v ON t.vintageId = v.id
            WHERE v.wineId = w.id AND t.deleted = 0 AND v.deleted = 0) AS avgHalves,
        (SELECT MAX(t.date) FROM tastings t JOIN vintages v ON t.vintageId = v.id
            WHERE v.wineId = w.id AND t.deleted = 0 AND v.deleted = 0) AS lastTastedDay,
        (SELECT p.sha256 FROM photos p WHERE p.wineId = w.id AND p.deleted = 0
            ORDER BY (p.kind = 'ETICHETTA') DESC, p.updatedAt DESC LIMIT 1) AS coverSha
    FROM wines w
    WHERE w.deleted = 0 AND w.mergedInto IS NULL
"""

@Dao
interface UserDao {
    @Upsert suspend fun upsert(user: UserEntity)
    @Query("SELECT * FROM users WHERE id = :id") suspend fun get(id: String): UserEntity?
    @Query("SELECT * FROM users WHERE isSelf = 0 ORDER BY displayName COLLATE NOCASE")
    fun observeFriends(): Flow<List<UserEntity>>
}

@Dao
interface WineDao {
    @Query("$SUMMARY_SELECT ORDER BY w.producer COLLATE NOCASE, w.name COLLATE NOCASE")
    fun observeSummaries(): Flow<List<WineSummary>>

    /** [match] è un'espressione FTS4 già sanificata (vedi [FtsQuery]). */
    @Query(
        "$SUMMARY_SELECT AND w.rowid IN (SELECT rowid FROM wines_fts WHERE wines_fts MATCH :match) " +
            "ORDER BY w.producer COLLATE NOCASE, w.name COLLATE NOCASE",
    )
    fun observeSearch(match: String): Flow<List<WineSummary>>

    @Query(
        "SELECT * FROM wines WHERE deleted = 0 AND mergedInto IS NULL " +
            "AND rowid IN (SELECT rowid FROM wines_fts WHERE wines_fts MATCH :match) LIMIT 200",
    )
    suspend fun searchOnce(match: String): List<WineEntity>

    @Query("SELECT * FROM wines WHERE id = :id") fun observe(id: String): Flow<WineEntity?>
    @Query("SELECT * FROM wines WHERE id = :id") suspend fun get(id: String): WineEntity?
    @Upsert suspend fun upsert(wine: WineEntity)

    @Query("SELECT * FROM vintages WHERE wineId = :wineId AND deleted = 0 ORDER BY year IS NULL, year DESC")
    fun observeVintages(wineId: String): Flow<List<VintageEntity>>
    @Query("SELECT * FROM vintages WHERE id = :id") suspend fun getVintage(id: String): VintageEntity?
    @Query("SELECT * FROM vintages WHERE wineId = :wineId AND deleted = 0 AND year IS :year LIMIT 1")
    suspend fun findVintage(wineId: String, year: Int?): VintageEntity?
    @Upsert suspend fun upsertVintage(vintage: VintageEntity)

    @Query("SELECT * FROM photos WHERE wineId = :wineId AND deleted = 0 ORDER BY updatedAt")
    fun observePhotos(wineId: String): Flow<List<PhotoEntity>>
    @Query("SELECT * FROM photos WHERE id = :id") suspend fun getPhoto(id: String): PhotoEntity?
    @Upsert suspend fun upsertPhoto(photo: PhotoEntity)

    @Query("SELECT * FROM wines WHERE deleted = 0 AND mergedInto IS NULL")
    fun observeActiveWines(): Flow<List<WineEntity>>

    @Query(
        "SELECT p.id, p.wineId, p.ocrText, p.embedding FROM photos p JOIN wines w ON w.id = p.wineId " +
            "WHERE p.deleted = 0 AND w.deleted = 0",
    )
    fun observePhotoIndex(): Flow<List<PhotoIndexRow>>

    @Query("SELECT id, sha256 FROM photos WHERE deleted = 0 AND embedding IS NULL LIMIT :limit")
    suspend fun photosMissingEmbedding(limit: Int): List<PhotoFileRow>

    /** L'impronta è un dato locale (non si sincronizza): non cambia updatedAt. */
    @Query("UPDATE photos SET embedding = :embedding WHERE id = :id")
    suspend fun setEmbedding(id: String, embedding: ByteArray)

    @Query("$SUMMARY_SELECT AND w.id IN (:ids)")
    suspend fun summariesByIds(ids: List<String>): List<WineSummary>
}

@Dao
interface TastingDao {
    @Query(
        """
        SELECT t.*, u.displayName AS authorName, v.year AS vintageYear
        FROM tastings t
        JOIN vintages v ON t.vintageId = v.id
        LEFT JOIN users u ON u.id = t.authorId
        WHERE v.wineId = :wineId AND t.deleted = 0 AND v.deleted = 0
        ORDER BY t.date DESC, t.updatedAt DESC
        """,
    )
    fun observeForWine(wineId: String): Flow<List<TastingWithContext>>

    @Query("SELECT * FROM tastings WHERE id = :id") suspend fun get(id: String): TastingEntity?

    @Query(
        """
        SELECT t.*, u.displayName AS authorName, v.year AS vintageYear
        FROM tastings t
        JOIN vintages v ON t.vintageId = v.id
        LEFT JOIN users u ON u.id = t.authorId
        WHERE v.wineId = :wineId AND t.deleted = 0 AND v.deleted = 0
        ORDER BY t.date DESC, t.updatedAt DESC LIMIT :limit
        """,
    )
    suspend fun latestForWine(wineId: String, limit: Int): List<TastingWithContext>
    @Upsert suspend fun upsert(tasting: TastingEntity)
}

@Dao
interface DescriptorDao {
    @Query("SELECT * FROM descriptors WHERE deleted = 0 ORDER BY predefined DESC, category, labelIt")
    fun observeAll(): Flow<List<DescriptorEntity>>

    @Query("SELECT COUNT(*) FROM descriptors WHERE predefined = 1") suspend fun countPredefined(): Int

    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertIfMissing(items: List<DescriptorEntity>)
    @Upsert suspend fun upsert(item: DescriptorEntity)
}
