package app.chevino.core.data.db

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert

/** Accesso "grezzo" a tutte le righe, tombstone compresi: serve a sync e backup. */
@Dao
interface SyncDao {
    @Query("SELECT * FROM users") suspend fun users(): List<UserEntity>
    @Query("SELECT * FROM wines") suspend fun wines(): List<WineEntity>
    @Query("SELECT * FROM vintages") suspend fun vintages(): List<VintageEntity>
    @Query("SELECT * FROM photos") suspend fun photos(): List<PhotoEntity>
    @Query("SELECT * FROM tastings") suspend fun tastings(): List<TastingEntity>
    @Query("SELECT * FROM descriptors WHERE predefined = 0") suspend fun customDescriptors(): List<DescriptorEntity>
    @Query("SELECT * FROM descriptors") suspend fun allDescriptors(): List<DescriptorEntity>
    @Query("SELECT * FROM cellars") suspend fun cellars(): List<CellarEntity>
    @Query("SELECT * FROM cellar_members") suspend fun members(): List<CellarMemberEntity>
    @Query("SELECT * FROM cellar_movements") suspend fun movements(): List<CellarMovementEntity>
    @Query("SELECT * FROM racks") suspend fun racks(): List<RackEntity>

    @Query("SELECT * FROM users WHERE id IN (:ids)") suspend fun usersById(ids: List<String>): List<UserEntity>
    @Query("SELECT * FROM wines WHERE id IN (:ids)") suspend fun winesById(ids: List<String>): List<WineEntity>
    @Query("SELECT * FROM vintages WHERE id IN (:ids)") suspend fun vintagesById(ids: List<String>): List<VintageEntity>
    @Query("SELECT * FROM photos WHERE id IN (:ids)") suspend fun photosById(ids: List<String>): List<PhotoEntity>
    @Query("SELECT * FROM tastings WHERE id IN (:ids)") suspend fun tastingsById(ids: List<String>): List<TastingEntity>
    @Query("SELECT * FROM descriptors WHERE id IN (:ids)") suspend fun descriptorsById(ids: List<String>): List<DescriptorEntity>
    @Query("SELECT * FROM cellars WHERE id IN (:ids)") suspend fun cellarsById(ids: List<String>): List<CellarEntity>
    @Query("SELECT * FROM cellar_members WHERE id IN (:ids)") suspend fun membersById(ids: List<String>): List<CellarMemberEntity>
    @Query("SELECT * FROM cellar_movements WHERE id IN (:ids)") suspend fun movementsById(ids: List<String>): List<CellarMovementEntity>
    @Query("SELECT * FROM racks WHERE id IN (:ids)") suspend fun racksById(ids: List<String>): List<RackEntity>

    @Upsert suspend fun upsertUsers(items: List<UserEntity>)
    @Upsert suspend fun upsertWines(items: List<WineEntity>)
    @Upsert suspend fun upsertVintages(items: List<VintageEntity>)
    @Upsert suspend fun upsertPhotos(items: List<PhotoEntity>)
    @Upsert suspend fun upsertTastings(items: List<TastingEntity>)
    @Upsert suspend fun upsertDescriptors(items: List<DescriptorEntity>)
    @Upsert suspend fun upsertCellars(items: List<CellarEntity>)
    @Upsert suspend fun upsertMembers(items: List<CellarMemberEntity>)
    @Upsert suspend fun upsertMovements(items: List<CellarMovementEntity>)
    @Upsert suspend fun upsertRacks(items: List<RackEntity>)

    /** Mantiene l'impronta visiva locale quando una foto viene aggiornata dal sync. */
    @Query("SELECT id, embedding FROM photos WHERE id IN (:ids) AND embedding IS NOT NULL")
    suspend fun embeddings(ids: List<String>): List<PhotoEmbeddingRow>

    @Query("DELETE FROM users WHERE id = :id") suspend fun deleteUser(id: String)
    @Query("DELETE FROM cellars WHERE id = :id") suspend fun deleteCellarHard(id: String)
    @Query("DELETE FROM racks WHERE cellarId = :cellarId") suspend fun deleteRacksOfCellar(cellarId: String)
    @Query("DELETE FROM cellar_members WHERE userId = :userId") suspend fun deleteMembersOf(userId: String)

    @Query("UPDATE users SET lastSyncAt = :at WHERE id = :id") suspend fun markSynced(id: String, at: Long)
}

data class PhotoEmbeddingRow(val id: String, val embedding: ByteArray)
