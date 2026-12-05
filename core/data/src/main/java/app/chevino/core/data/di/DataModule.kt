package app.chevino.core.data.di

import android.content.Context
import androidx.room.Room
import app.chevino.core.data.db.ChevinoDatabase
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DataModule {
    @Provides @Singleton
    fun database(@ApplicationContext context: Context): ChevinoDatabase =
        Room.databaseBuilder(context, ChevinoDatabase::class.java, ChevinoDatabase.NAME).build()

    @Provides fun userDao(db: ChevinoDatabase) = db.userDao()
    @Provides fun wineDao(db: ChevinoDatabase) = db.wineDao()
    @Provides fun tastingDao(db: ChevinoDatabase) = db.tastingDao()
    @Provides fun descriptorDao(db: ChevinoDatabase) = db.descriptorDao()
    @Provides fun cellarDao(db: ChevinoDatabase) = db.cellarDao()
    @Provides fun syncDao(db: ChevinoDatabase) = db.syncDao()
}
