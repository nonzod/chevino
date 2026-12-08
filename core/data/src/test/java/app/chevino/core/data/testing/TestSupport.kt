package app.chevino.core.data.testing

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.chevino.core.data.ChangeClock
import app.chevino.core.data.db.ChevinoDatabase
import app.chevino.core.data.db.RoomTransactionRunner
import app.chevino.core.data.repo.CellarRepositoryImpl
import app.chevino.core.data.repo.TastingRepositoryImpl
import app.chevino.core.data.repo.WineRepositoryImpl
import app.chevino.core.data.sync.DuplicatesRepositoryImpl
import app.chevino.core.data.sync.MergeEngine
import app.chevino.core.data.sync.MergedWineRepair
import app.chevino.core.domain.IdentityRepository
import app.chevino.core.model.DisplayName
import app.chevino.core.model.Identity
import app.chevino.core.model.Outcome
import app.chevino.core.model.ProfileError
import app.chevino.core.model.asSuccess
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Identità in memoria, al posto del DataStore. */
class FakeIdentity(initial: Identity?) : IdentityRepository {
    private val state = MutableStateFlow(initial)
    override val identity: StateFlow<Identity?> = state
    override suspend fun current(): Identity? = state.value
    override suspend fun register(displayName: String): Outcome<ProfileError, Identity> {
        val id = state.value?.copy(displayName = DisplayName.normalize(displayName))
            ?: Identity("u" + System.nanoTime(), "d" + System.nanoTime(), DisplayName.normalize(displayName))
        state.value = id
        return id.asSuccess()
    }
    override suspend fun rename(displayName: String): Outcome<ProfileError, Unit> {
        state.value = state.value?.copy(displayName = displayName)
        return Outcome.success()
    }
    fun set(identity: Identity?) { state.value = identity }
}

fun memoryDb(): ChevinoDatabase =
    Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), ChevinoDatabase::class.java)
        .allowMainThreadQueries().build()

/** Un "telefono" finto: database in memoria, identità, orologio e repository veri. */
class TestPhone(val userId: String, val name: String = userId) {
    val identity = FakeIdentity(Identity(userId, "dev$userId", name))
    val db: ChevinoDatabase = memoryDb()
    val clock = ChangeClock(identity)
    val dao = db.syncDao()
    val repair = MergedWineRepair(dao, clock)
    val merge = MergeEngine(db, dao, clock, repair)
    val duplicates = DuplicatesRepositoryImpl(db, dao, repair, Dispatchers.Unconfined)
    val cellars = CellarRepositoryImpl(db, db.cellarDao(), clock, identity)
    val wines = WineRepositoryImpl(db, db.wineDao(), clock)
    val tastings = TastingRepositoryImpl(db.tastingDao(), clock)
    val tx = RoomTransactionRunner(db)

    suspend fun now() = clock.next()

    fun close() = db.close()
}

/** Il valore di un esito riuscito; fa fallire il test altrimenti. */
fun <E, T> Outcome<E, T>.ok(): T = when (this) {
    is Outcome.Success -> value
    is Outcome.Failure -> throw AssertionError("Atteso successo, ottenuto $error")
}

/** L'errore di un esito fallito; fa fallire il test altrimenti. */
fun <E, T> Outcome<E, T>.err(): E = when (this) {
    is Outcome.Failure -> error
    is Outcome.Success -> throw AssertionError("Atteso errore, ottenuto $value")
}
