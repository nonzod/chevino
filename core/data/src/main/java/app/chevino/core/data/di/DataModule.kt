package app.chevino.core.data.di

import android.content.Context
import androidx.room.Room
import app.chevino.core.data.backup.BackupReminderStoreImpl
import app.chevino.core.data.backup.BackupRepositoryImpl
import app.chevino.core.data.db.ChevinoDatabase
import app.chevino.core.data.db.RoomTransactionRunner
import app.chevino.core.data.identity.IdentityStore
import app.chevino.core.data.photo.PhotoRepositoryImpl
import app.chevino.core.data.photo.PhotoStore
import app.chevino.core.data.repo.CellarRepositoryImpl
import app.chevino.core.data.repo.DescriptorRepositoryImpl
import app.chevino.core.data.repo.LabelReviewRepositoryImpl
import app.chevino.core.data.repo.TastingRepositoryImpl
import app.chevino.core.data.repo.UserRepositoryImpl
import app.chevino.core.data.repo.WineRepositoryImpl
import app.chevino.core.data.search.SearchRepositoryImpl
import app.chevino.core.data.stats.StatsRepositoryImpl
import app.chevino.core.data.sync.DuplicatesRepositoryImpl
import app.chevino.core.domain.BackupReminderStore
import app.chevino.core.domain.BackupRepository
import app.chevino.core.domain.CellarRepository
import app.chevino.core.domain.DescriptorRepository
import app.chevino.core.domain.DuplicatesRepository
import app.chevino.core.domain.IdentityRepository
import app.chevino.core.domain.LabelReviewRepository
import app.chevino.core.domain.PhotoFiles
import app.chevino.core.domain.PhotoRepository
import app.chevino.core.domain.SearchRepository
import app.chevino.core.domain.StatsRepository
import app.chevino.core.domain.TastingRepository
import app.chevino.core.domain.TransactionRunner
import app.chevino.core.domain.UserRepository
import app.chevino.core.domain.WineRepository
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {
    @Provides @Singleton
    fun database(@ApplicationContext context: Context): ChevinoDatabase =
        Room.databaseBuilder(context, ChevinoDatabase::class.java, ChevinoDatabase.NAME).build()

    @Provides fun userDao(db: ChevinoDatabase) = db.userDao()
    @Provides fun wineDao(db: ChevinoDatabase) = db.wineDao()
    @Provides fun tastingDao(db: ChevinoDatabase) = db.tastingDao()
    @Provides fun descriptorDao(db: ChevinoDatabase) = db.descriptorDao()
    @Provides fun cellarDao(db: ChevinoDatabase) = db.cellarDao()
    @Provides fun syncDao(db: ChevinoDatabase) = db.syncDao()
    @Provides fun labelReviewDao(db: ChevinoDatabase) = db.labelReviewDao()
}

/** Collega i contratti del dominio alle implementazioni di questo modulo. */
@Module
@InstallIn(SingletonComponent::class)
abstract class RepositoryModule {
    @Binds abstract fun transactions(impl: RoomTransactionRunner): TransactionRunner
    @Binds abstract fun identity(impl: IdentityStore): IdentityRepository
    @Binds abstract fun users(impl: UserRepositoryImpl): UserRepository
    @Binds abstract fun wines(impl: WineRepositoryImpl): WineRepository
    @Binds abstract fun photos(impl: PhotoRepositoryImpl): PhotoRepository
    @Binds abstract fun photoFiles(impl: PhotoStore): PhotoFiles
    @Binds abstract fun labelReviews(impl: LabelReviewRepositoryImpl): LabelReviewRepository
    @Binds abstract fun tastings(impl: TastingRepositoryImpl): TastingRepository
    @Binds abstract fun descriptors(impl: DescriptorRepositoryImpl): DescriptorRepository
    @Binds abstract fun cellars(impl: CellarRepositoryImpl): CellarRepository
    @Binds abstract fun stats(impl: StatsRepositoryImpl): StatsRepository
    @Binds abstract fun search(impl: SearchRepositoryImpl): SearchRepository
    @Binds abstract fun backup(impl: BackupRepositoryImpl): BackupRepository
    @Binds abstract fun backupReminder(impl: BackupReminderStoreImpl): BackupReminderStore
    @Binds abstract fun duplicates(impl: DuplicatesRepositoryImpl): DuplicatesRepository
}
