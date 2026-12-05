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
    version = 2,
    exportSchema = true,
    autoMigrations = [
        AutoMigration(from = 1, to = 2),
    ],
)
@TypeConverters(Converters::class)
abstract class ChevinoDatabase : RoomDatabase() {
    abstract fun userDao(): UserDao
    abstract fun wineDao(): WineDao
    abstract fun tastingDao(): TastingDao
    abstract fun descriptorDao(): DescriptorDao
    abstract fun cellarDao(): CellarDao

    companion object {
        const val NAME = "chevino.db"
    }
}
