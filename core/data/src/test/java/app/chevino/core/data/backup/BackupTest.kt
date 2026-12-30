package app.chevino.core.data.backup

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import app.chevino.core.common.Hashing
import app.chevino.core.data.ChangeClock
import app.chevino.core.data.db.CellarEntity
import app.chevino.core.data.db.CellarMovementEntity
import app.chevino.core.data.db.ChevinoDatabase
import app.chevino.core.data.db.PhotoEntity
import app.chevino.core.data.db.TastingEntity
import app.chevino.core.data.db.UserEntity
import app.chevino.core.data.db.VintageEntity
import app.chevino.core.data.db.WineEntity
import app.chevino.core.data.identity.IdentityStore
import app.chevino.core.data.photo.PhotoStore
import app.chevino.core.data.sync.MergeEngine
import app.chevino.core.data.sync.MergedWineRepair
import app.chevino.core.data.testing.err
import app.chevino.core.data.testing.memoryDb
import app.chevino.core.data.testing.ok
import app.chevino.core.model.BackupError
import app.chevino.core.model.Ids
import app.chevino.core.model.MovementReason
import app.chevino.core.model.PhotoKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.ByteArrayOutputStream

@RunWith(RobolectricTestRunner::class)
class BackupTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val identity = IdentityStore(context)
    private val photos = PhotoStore(context, Dispatchers.Unconfined)
    private val appScope = TestScope(UnconfinedTestDispatcher())

    private fun repo(db: ChevinoDatabase): BackupRepositoryImpl {
        val clock = ChangeClock(identity)
        val dao = db.syncDao()
        return BackupRepositoryImpl(
            context, db, dao, MergeEngine(db, dao, clock, MergedWineRepair(dao, clock)), photos, identity, clock,
            BackupReminderStoreImpl(context),
            appScope, Dispatchers.Unconfined,
        )
    }

    @Test
    fun `ripristino su telefono nuovo riprende dati, foto e identità`() = runTest {
        val me = identity.register("Anna").ok()
        val db1 = memoryDb()
        val dao = db1.syncDao()
        val jpeg = byteArrayOf(1, 2, 3, 4, 5)
        val sha = Hashing.sha256(jpeg)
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
        val db2 = memoryDb()
        db2.syncDao().upsertUsers(listOf(UserEntity(fresh, "Anna", true, "1")))
        db2.syncDao().upsertCellars(listOf(CellarEntity("c-default", "La mia cantina", false, fresh, "1")))

        val restored = repo(db2).restoreFrom { zip.toByteArray().inputStream() }.ok()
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
        val again = repo(db2).restoreFrom { zip.toByteArray().inputStream() }.ok()
        assertFalse(again.identityRestored)
        assertEquals(0, again.stats.total)
        db2.close()
    }

    @Test
    fun `un file qualsiasi viene rifiutato senza toccare i dati`() = runTest {
        identity.register("Anna")
        val db = memoryDb()
        assertEquals(BackupError.NotABackup, repo(db).restoreFrom { "non è uno zip".byteInputStream() }.err())
        assertTrue(db.syncDao().wines().isEmpty())
        db.close()
    }

    @Test
    fun `un backup con dati danneggiati non cambia identità`() = runTest {
        val me = identity.register("Anna").ok()
        val zip = ByteArrayOutputStream()
        java.util.zip.ZipOutputStream(zip).use { z ->
            z.putNextEntry(java.util.zip.ZipEntry("manifest.json"))
            z.write("""{"format":"chevino-backup","userId":"${Ids.newId()}","displayName":"Altro","createdAt":0,"photos":0}""".toByteArray())
            z.closeEntry()
            z.putNextEntry(java.util.zip.ZipEntry("data.json"))
            z.write("{ non è json".toByteArray())
            z.closeEntry()
        }
        val db = memoryDb()
        assertEquals(BackupError.Corrupted, repo(db).restoreFrom { zip.toByteArray().inputStream() }.err())
        assertEquals(me.userId, identity.current()!!.userId)
        db.close()
    }
}
