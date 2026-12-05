package app.chevino.core.data.backup

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.chevino.core.data.ChangeClock
import app.chevino.core.data.db.CellarEntity
import app.chevino.core.data.db.CellarMovementEntity
import app.chevino.core.data.db.ChevinoDatabase
import app.chevino.core.data.db.PhotoEntity
import app.chevino.core.data.db.TastingEntity
import app.chevino.core.data.db.UserEntity
import app.chevino.core.data.db.VintageEntity
import app.chevino.core.data.db.WineEntity
import app.chevino.core.data.identity.IdentityRepository
import app.chevino.core.data.photo.PhotoStore
import app.chevino.core.data.sync.MergeEngine
import app.chevino.core.model.Ids
import app.chevino.core.model.MovementReason
import app.chevino.core.model.PhotoKind
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.ByteArrayOutputStream
import java.security.MessageDigest

@RunWith(RobolectricTestRunner::class)
class BackupTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val identity = IdentityRepository(context)
    private val photos = PhotoStore(context)

    private fun newDb() = Room.inMemoryDatabaseBuilder(context, ChevinoDatabase::class.java).allowMainThreadQueries().build()

    private fun repo(db: ChevinoDatabase): BackupRepository {
        val clock = ChangeClock(identity)
        return BackupRepository(context, db, db.syncDao(), MergeEngine(db, db.syncDao(), clock), photos, identity, clock)
    }

    @Test
    fun `ripristino su telefono nuovo riprende dati, foto e identità`() = runTest {
        val me = identity.register("Anna")
        val db1 = newDb()
        val dao = db1.syncDao()
        val jpeg = byteArrayOf(1, 2, 3, 4, 5)
        val sha = MessageDigest.getInstance("SHA-256").digest(jpeg).joinToString("") { "%02x".format(it) }
        photos.file(sha).apply { parentFile?.mkdirs() }.writeBytes(jpeg)

        dao.upsertUsers(listOf(UserEntity(me.userId, "Anna", true, "1")))
        dao.upsertWines(listOf(WineEntity("w1", "Gaja", "Barbaresco", createdBy = me.userId, updatedAt = "1")))
        dao.upsertVintages(listOf(VintageEntity("v1", "w1", 2017, me.userId, "1")))
        dao.upsertTastings(listOf(TastingEntity("t1", "v1", me.userId, 0, 9, updatedAt = "1")))
        dao.upsertPhotos(listOf(PhotoEntity("p1", "w1", "v1", PhotoKind.ETICHETTA, sha, 1, 1, createdBy = me.userId, updatedAt = "1")))
        dao.upsertCellars(listOf(CellarEntity("c1", "Casa", false, me.userId, "1")))
        dao.upsertMovements(listOf(CellarMovementEntity("m1", "c1", "v1", 3, MovementReason.ACQUISTO, 0, me.userId, updatedAt = "1")))

        val zip = ByteArrayOutputStream()
        val result = repo(db1).export(zip)
        assertEquals(1, result.photos)
        db1.close()

        // Telefono nuovo: identità diversa, DB con la sola cantina vuota di default, nessuna foto.
        val fresh = Ids.newId()
        identity.adopt(fresh, "Anna")
        photos.file(sha).delete()
        val db2 = newDb()
        db2.syncDao().upsertUsers(listOf(UserEntity(fresh, "Anna", true, "1")))
        db2.syncDao().upsertCellars(listOf(CellarEntity("c-default", "La mia cantina", false, fresh, "1")))

        val restored = repo(db2).restore(zip.toByteArray().inputStream())
        assertTrue(restored.identityRestored)
        assertEquals(me.userId, identity.current()!!.userId)
        assertEquals(1, restored.photos)
        assertTrue(photos.exists(sha))
        assertEquals(me.userId, db2.syncDao().tastingsById(listOf("t1")).single().authorId)
        assertEquals(listOf("c1"), db2.syncDao().cellars().map { it.id })
        assertEquals(3, db2.cellarDao().bottlesForWine("w1", me.userId))
        val users = db2.syncDao().users()
        assertEquals(listOf(me.userId), users.map { it.id })
        assertTrue(users.single().isSelf)

        // Ripristinare di nuovo non duplica nulla.
        val again = repo(db2).restore(zip.toByteArray().inputStream())
        assertFalse(again.identityRestored)
        assertEquals(0, again.stats.total)
        db2.close()
    }

    @Test(expected = InvalidBackupException::class)
    fun `un file qualsiasi viene rifiutato`() = runTest {
        identity.register("Anna")
        repo(newDb()).restore("non è uno zip".byteInputStream())
    }
}
