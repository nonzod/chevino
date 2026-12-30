package app.chevino.core.data.db

import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.AutoMigrationSpec
import androidx.sqlite.db.SupportSQLiteDatabase
import app.chevino.core.model.LegacyWineType

@Database(
    entities = [
        UserEntity::class,
        WineEntity::class,
        WineFts::class,
        VintageEntity::class,
        PhotoEntity::class,
        TastingEntity::class,
        DescriptorEntity::class,
        CellarEntity::class,
        CellarMemberEntity::class,
        CellarMovementEntity::class,
        RackEntity::class,
        LabelReviewEntity::class,
    ],
    version = 7,
    exportSchema = true,
    autoMigrations = [
        AutoMigration(from = 1, to = 2),
        AutoMigration(from = 2, to = 3),
        AutoMigration(from = 3, to = 4),
        AutoMigration(from = 4, to = 5, spec = SplitWineTypeMigration::class),
        AutoMigration(from = 5, to = 6),
        AutoMigration(from = 6, to = 7),
    ],
)
@TypeConverters(Converters::class)
abstract class ChevinoDatabase : RoomDatabase() {
    abstract fun userDao(): UserDao
    abstract fun wineDao(): WineDao
    abstract fun tastingDao(): TastingDao
    abstract fun descriptorDao(): DescriptorDao
    abstract fun cellarDao(): CellarDao
    abstract fun syncDao(): SyncDao
    abstract fun labelReviewDao(): LabelReviewDao

    companion object {
        const val NAME = "chevino.db"
    }
}

/**
 * v4 → v5: il vecchio tipo unico si divide in colore (colonna "type") e tipologia (nuova colonna
 * "style"), come in [LegacyWineType]. Non si tocca updatedAt: ogni telefono fa la stessa conversione.
 */
internal class SplitWineTypeMigration : AutoMigrationSpec {
    override fun onPostMigrate(db: SupportSQLiteDatabase) {
        for (old in listOf("ROSSO", "BIANCO", "ROSATO", "BOLLICINE", "DOLCE", "FORTIFICATO")) {
            val (color, style) = LegacyWineType.split(old)
            db.execSQL("UPDATE wines SET type = ?, style = ? WHERE type = ?", arrayOf(color?.name, style?.name, old))
        }
    }
}
