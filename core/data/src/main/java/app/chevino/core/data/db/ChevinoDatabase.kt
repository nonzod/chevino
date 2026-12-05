package app.chevino.core.data.db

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
    ],
    version = 1,
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class ChevinoDatabase : RoomDatabase() {
    abstract fun userDao(): UserDao
    abstract fun wineDao(): WineDao
    abstract fun tastingDao(): TastingDao
    abstract fun descriptorDao(): DescriptorDao

    companion object {
        const val NAME = "chevino.db"
    }
}
