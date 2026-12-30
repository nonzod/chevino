package app.chevino.core.data.db

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface LabelReviewDao {
    @Upsert suspend fun upsert(review: LabelReviewEntity)

    @Query("SELECT * FROM label_reviews WHERE wineId = :wineId") fun observe(wineId: String): Flow<LabelReviewEntity?>

    @Query("SELECT * FROM label_reviews WHERE proposed IS NULL ORDER BY createdAt LIMIT 1") suspend fun firstPending(): LabelReviewEntity?

    @Query("UPDATE label_reviews SET attempts = attempts + 1 WHERE wineId = :wineId") suspend fun countAttempt(wineId: String)

    @Query("UPDATE label_reviews SET proposed = :proposed WHERE wineId = :wineId") suspend fun setProposed(wineId: String, proposed: String)

    @Query("DELETE FROM label_reviews WHERE wineId = :wineId") suspend fun delete(wineId: String)

    /** Vini eliminati o uniti ad altri: non c'è più niente da correggere. */
    @Query("DELETE FROM label_reviews WHERE wineId NOT IN (SELECT id FROM wines WHERE deleted = 0 AND mergedInto IS NULL)")
    suspend fun deleteOrphans()

    @Transaction
    suspend fun claimNext(): LabelReviewEntity? {
        deleteOrphans()
        val next = firstPending() ?: return null
        countAttempt(next.wineId)
        return next.copy(attempts = next.attempts + 1)
    }
}
