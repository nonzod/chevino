package app.chevino.core.data.backup

import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import app.chevino.core.data.ChangeClock
import app.chevino.core.data.db.ChevinoDatabase
import app.chevino.core.data.db.SyncDao
import app.chevino.core.data.identity.IdentityRepository
import app.chevino.core.data.photo.PhotoStore
import app.chevino.core.data.sync.MergeEngine
import app.chevino.core.data.sync.MergeStats
import app.chevino.core.data.sync.SyncBundle
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
data class BackupManifest(
    val format: String = FORMAT,
    val version: Int = 1,
    val userId: String,
    val displayName: String,
    val createdAt: Long,
    val photos: Int,
) {
    companion object { const val FORMAT = "chevino-backup" }
}

data class BackupResult(val photos: Int, val bytes: Long)

data class RestoreResult(val stats: MergeStats, val photos: Int, val identityRestored: Boolean, val from: String)

class InvalidBackupException(message: String) : Exception(message)

/**
 * Backup su file zip: manifest.json + data.json (tutti i dati, cantine personali incluse) + photos/.
 * Il ripristino passa dal motore di merge: non cancella mai ciò che c'è già sul telefono.
 */
@Singleton
class BackupRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val db: ChevinoDatabase,
    private val dao: SyncDao,
    private val merge: MergeEngine,
    private val photos: PhotoStore,
    private val identity: IdentityRepository,
    private val clock: ChangeClock,
) {
    suspend fun export(target: Uri): BackupResult = withContext(Dispatchers.IO) {
        val out = context.contentResolver.openOutputStream(target, "wt") ?: throw InvalidBackupException("cannot open")
        out.use { export(it) }
    }

    suspend fun export(output: OutputStream): BackupResult = withContext(Dispatchers.IO) {
        val me = checkNotNull(identity.current())
        val bundle = merge.export(peerUserId = null)
        val shas = bundle.photoShas.filter { photos.exists(it) }
        val counting = CountingStream(output)
        ZipOutputStream(counting).use { zip ->
            zip.putNextEntry(ZipEntry(MANIFEST))
            zip.write(json.encodeToString(BackupManifest.serializer(), BackupManifest(userId = me.userId, displayName = me.displayName, createdAt = System.currentTimeMillis(), photos = shas.size)).toByteArray())
            zip.closeEntry()
            zip.putNextEntry(ZipEntry(DATA))
            zip.write(SyncBundle.json.encodeToString(SyncBundle.serializer(), bundle).toByteArray())
            zip.closeEntry()
            for (sha in shas) {
                // Le foto sono già JPEG compressi: inutile ricomprimerle.
                zip.setLevel(0)
                zip.putNextEntry(ZipEntry("$PHOTOS$sha.jpg"))
                photos.file(sha).inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
        BackupResult(shas.size, counting.count)
    }

    suspend fun restore(source: Uri): RestoreResult = withContext(Dispatchers.IO) {
        val input = context.contentResolver.openInputStream(source) ?: throw InvalidBackupException("cannot open")
        input.use { restore(it) }
    }

    suspend fun restore(input: java.io.InputStream): RestoreResult = withContext(Dispatchers.IO) {
        val tmp = File(context.cacheDir, "restore").apply { deleteRecursively(); mkdirs() }
        try {
            var manifest: BackupManifest? = null
            var data: ByteArray? = null
            val received = mutableMapOf<String, File>()
            ZipInputStream(input.buffered()).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    val name = entry.name
                    when {
                        name == MANIFEST -> manifest = runCatching {
                            json.decodeFromString(BackupManifest.serializer(), zip.readBytes().decodeToString())
                        }.getOrNull()
                        name == DATA -> data = zip.readBytes()
                        name.startsWith(PHOTOS) && name.endsWith(".jpg") -> {
                            val sha = name.removePrefix(PHOTOS).removeSuffix(".jpg")
                            if (SHA.matches(sha) && !photos.exists(sha)) {
                                val f = File(tmp, sha)
                                f.outputStream().use { zip.copyTo(it) }
                                received[sha] = f
                            }
                        }
                    }
                }
            }
            val m = manifest?.takeIf { it.format == BackupManifest.FORMAT } ?: throw InvalidBackupException("not a Chevino backup")
            val bundle = runCatching {
                SyncBundle.decode(checkNotNull(data).decodeToString())
            }.getOrElse { throw InvalidBackupException("corrupted data") }

            var photoCount = 0
            for ((sha, file) in received) if (photos.adopt(sha, file)) photoCount++

            val restoredIdentity = maybeAdoptIdentity(m)
            val stats = merge.apply(bundle)
            if (restoredIdentity) {
                identity.current()?.let { me ->
                    dao.upsertUsers(listOf(app.chevino.core.data.db.UserEntity(me.userId, me.displayName, true, clock.next())))
                }
            }
            RestoreResult(stats, photoCount, restoredIdentity, m.displayName)
        } finally {
            tmp.deleteRecursively()
        }
    }

    /**
     * Su un telefono ancora vuoto (nessun vino o bevuta propria) il backup di un'altra identità
     * è quasi certamente "me su un telefono nuovo": si riprende l'identità, così le bevute restano
     * modificabili e le cantine personali tornano proprie.
     */
    private suspend fun maybeAdoptIdentity(m: BackupManifest): Boolean {
        val me = identity.current() ?: return false
        if (m.userId == me.userId) return false
        val hasOwnData = dao.tastings().any { it.authorId == me.userId } || dao.wines().any { it.createdBy == me.userId }
        if (hasOwnData) return false
        val oldId = me.userId
        identity.adopt(m.userId, m.displayName)
        db.withTransaction {
            // L'identità appena creata sparisce: la sua riga utente e la cantina personale vuota.
            dao.deleteUser(oldId)
            val emptyCellars = dao.cellars().filter { it.createdBy == oldId && !it.shared }
                .filter { c -> dao.movements().none { it.cellarId == c.id } }
            for (c in emptyCellars) {
                dao.deleteRacksOfCellar(c.id)
                dao.deleteCellarHard(c.id)
            }
            dao.deleteMembersOf(oldId)
        }
        return true
    }

    private class CountingStream(private val out: OutputStream) : OutputStream() {
        var count = 0L
        override fun write(b: Int) { out.write(b); count++ }
        override fun write(b: ByteArray, off: Int, len: Int) { out.write(b, off, len); count += len }
        override fun flush() = out.flush()
        override fun close() = out.close()
    }

    companion object {
        const val MANIFEST = "manifest.json"
        const val DATA = "data.json"
        const val PHOTOS = "photos/"
        const val MIME = "application/zip"
        private val SHA = Regex("[0-9a-f]{64}")
        private val json = Json { ignoreUnknownKeys = true }
    }
}
