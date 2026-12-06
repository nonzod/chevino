package app.chevino.core.data.db

import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters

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
    ],
    version = 4,
    exportSchema = true,
    autoMigrations = [
        AutoMigration(from = 1, to = 2),
        AutoMigration(from = 2, to = 3),
        AutoMigration(from = 3, to = 4),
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

    companion object {
        const val NAME = "chevino.db"
    }
}
