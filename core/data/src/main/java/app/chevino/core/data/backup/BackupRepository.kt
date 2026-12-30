package app.chevino.core.data.backup

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.util.Log
import androidx.room.withTransaction
import app.chevino.core.common.ApplicationScope
import app.chevino.core.common.IoDispatcher
import app.chevino.core.common.runCatchingCancellable
import app.chevino.core.data.ChangeClock
import app.chevino.core.data.db.ChevinoDatabase
import app.chevino.core.data.db.SyncDao
import app.chevino.core.data.db.UserEntity
import app.chevino.core.data.identity.IdentityStore
import app.chevino.core.data.photo.PhotoStore
import app.chevino.core.data.sync.MergeEngine
import app.chevino.core.data.sync.NewerFormatException
import app.chevino.core.data.sync.SyncBundle
import app.chevino.core.domain.BackupReminderStore
import app.chevino.core.domain.BackupRepository
import app.chevino.core.model.BackupError
import app.chevino.core.model.BackupResult
import app.chevino.core.model.Identity
import app.chevino.core.model.Ids
import app.chevino.core.model.Outcome
import app.chevino.core.model.PhotoHash
import app.chevino.core.model.RestoreResult
import app.chevino.core.model.asFailure
import app.chevino.core.model.asSuccess
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.io.File
import java.io.InputStream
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

/** Errore di dominio durante la lettura del file, per uscire dai cicli annidati. */
private class BackupFailure(val error: BackupError) : Exception(null, null, false, false)

/**
 * Backup su file zip: manifest.json + data.json (tutti i dati, cantine personali incluse) + photos/.
 *
 * Il ripristino passa dal motore di merge (non cancella mai ciò che c'è già) ed è atomico: il file
 * si legge e si controlla tutto prima di toccare il database, poi i dati entrano in una sola
 * transazione. Export e ripristino girano nello scope dell'app: chiudere la schermata non li
 * interrompe a metà. Un'operazione alla volta.
 */
@Singleton
class BackupRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val db: ChevinoDatabase,
    private val dao: SyncDao,
    private val merge: MergeEngine,
    private val photos: PhotoStore,
    private val identity: IdentityStore,
    private val clock: ChangeClock,
    private val reminder: BackupReminderStore,
    @ApplicationScope private val appScope: CoroutineScope,
    @IoDispatcher private val io: CoroutineDispatcher,
) : BackupRepository {
    private val lock = Mutex()

    /** Esegue [block] nello scope dell'app: la cancellazione di chi chiama non lo interrompe. */
    private suspend fun <T> detached(block: suspend () -> T): T = appScope.async(io) { lock.withLock { block() } }.await()

    override suspend fun export(target: String): Outcome<BackupError, BackupResult> = detached {
        val uri = Uri.parse(target)
        val result = attempt {
            val out = context.contentResolver.openOutputStream(uri, "wt") ?: throw BackupFailure(BackupError.CannotOpen)
            out.use { export(it) }
        }
        when (result) {
            // Niente file a metà: se qualcosa è andato storto il documento creato si toglie.
            is Outcome.Failure -> runCatching { DocumentsContract.deleteDocument(context.contentResolver, uri) }
            // Il prossimo promemoria tra un mese. Un errore qui non rende fallito il backup.
            is Outcome.Success -> runCatchingCancellable { reminder.restart(System.currentTimeMillis()) }
        }
        result
    }

    /** Scrive il backup su [output] (zip non cifrato: il formato è documentato). */
    internal suspend fun export(output: OutputStream): BackupResult = withContext(io) {
        val me = checkNotNull(identity.current()) { "Onboarding non completato" }
        val bundle = merge.export(peerUserId = null)
        val shas = bundle.photoShas.filter { photos.exists(it) }
        val counting = CountingStream(output)
        ZipOutputStream(counting).use { zip ->
            zip.putNextEntry(ZipEntry(MANIFEST))
            val manifest = BackupManifest(userId = me.userId, displayName = me.displayName, createdAt = System.currentTimeMillis(), photos = shas.size)
            zip.write(json.encodeToString(BackupManifest.serializer(), manifest).toByteArray())
            zip.closeEntry()
            zip.putNextEntry(ZipEntry(DATA))
            zip.write(bundle.encode().toByteArray())
            zip.closeEntry()
            // Le foto sono già JPEG compressi: inutile ricomprimerle.
            zip.setLevel(0)
            for (sha in shas) {
                zip.putNextEntry(ZipEntry("$PHOTOS$sha.jpg"))
                photos.file(sha).inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
        BackupResult(shas.size, counting.count)
    }

    override suspend fun restore(source: String): Outcome<BackupError, RestoreResult> = restoreFrom {
        context.contentResolver.openInputStream(Uri.parse(source)) ?: throw BackupFailure(BackupError.CannotOpen)
    }

    /** Ripristino da un flusso qualsiasi (lo apre [open], dentro l'operazione). */
    internal suspend fun restoreFrom(open: () -> InputStream): Outcome<BackupError, RestoreResult> = detached {
        attempt { open().use { restore(it) } }
    }

    /** Prima legge e controlla tutto, poi scrive in una transazione. */
    private suspend fun restore(input: InputStream): RestoreResult = withContext(io) {
        val tmp = File(context.cacheDir, "restore-${System.nanoTime()}").apply { mkdirs() }
        try {
            val content = read(input, tmp)
            val me = checkNotNull(identity.current()) { "Onboarding non completato" }
            val adopt = shouldAdopt(content.manifest, me)
            val selfId = if (adopt) content.manifest.userId else me.userId

            val stats = db.withTransaction {
                if (adopt) dropFreshIdentity(me.userId)
                val stats = merge.applyInTransaction(content.bundle, selfId)
                if (adopt) {
                    dao.upsertUsers(listOf(UserEntity(selfId, content.manifest.displayName.ifBlank { me.displayName }, true, clock.next())))
                }
                stats
            }
            // Solo a dati salvati: l'identità passa a quella del backup e le foto entrano nell'archivio.
            if (adopt) identity.adopt(content.manifest.userId, content.manifest.displayName)
            var photoCount = 0
            for ((sha, file) in content.photos) if (photos.adopt(sha, file)) photoCount++
            RestoreResult(stats, photoCount, adopt, content.manifest.displayName)
        } finally {
            tmp.deleteRecursively()
        }
    }

    private class Content(val manifest: BackupManifest, val bundle: SyncBundle, val photos: Map<String, File>)

    private fun read(input: InputStream, tmp: File): Content {
        var manifest: BackupManifest? = null
        var data: ByteArray? = null
        val received = mutableMapOf<String, File>()
        ZipInputStream(input.buffered()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                val name = entry.name
                when {
                    name == MANIFEST -> manifest = runCatching {
                        json.decodeFromString(BackupManifest.serializer(), SyncBundle.readLimited(zip, MAX_MANIFEST).decodeToString())
                    }.getOrNull()
                    name == DATA -> data = SyncBundle.readLimited(zip, SyncBundle.MAX_DECODED_BYTES)
                    name.startsWith(PHOTOS) && name.endsWith(".jpg") -> {
                        // Il nome deve essere un hash: niente percorsi (zip slip) né file arbitrari.
                        val sha = name.removePrefix(PHOTOS).removeSuffix(".jpg")
                        if (PhotoHash.isValid(sha) && !photos.exists(sha) && sha !in received) {
                            val f = File(tmp, sha)
                            f.outputStream().use { out -> copyLimited(zip, out, MAX_PHOTO) }
                            received[sha] = f
                        }
                    }
                }
            }
        }
        val m = manifest?.takeIf { it.format == BackupManifest.FORMAT } ?: throw BackupFailure(BackupError.NotABackup)
        val bundle = try {
            SyncBundle.decode(checkNotNull(data) { "data.json mancante" }.decodeToString())
        } catch (e: NewerFormatException) {
            throw BackupFailure(BackupError.NewerVersion)
        } catch (e: IllegalStateException) {
            throw BackupFailure(BackupError.Corrupted)
        } catch (e: IllegalArgumentException) {
            throw BackupFailure(BackupError.Corrupted)
        }
        return Content(m, bundle, received)
    }

    /**
     * Su un telefono ancora vuoto (nessun vino o bevuta propria) il backup di un'altra identità
     * è quasi certamente "me su un telefono nuovo": si riprende l'identità, così le bevute restano
     * modificabili e le cantine personali tornano proprie.
     */
    private suspend fun shouldAdopt(m: BackupManifest, me: Identity): Boolean {
        if (m.userId == me.userId || !Ids.isValid(m.userId)) return false
        val hasOwnData = dao.tastings().any { it.authorId == me.userId } || dao.wines().any { it.createdBy == me.userId }
        return !hasOwnData
    }

    /** L'identità appena creata sparisce: la sua riga utente e la cantina personale vuota. In transazione. */
    private suspend fun dropFreshIdentity(oldId: String) {
        dao.deleteUser(oldId)
        val movements = dao.movements()
        val emptyCellars = dao.cellars().filter { c -> c.createdBy == oldId && !c.shared && movements.none { it.cellarId == c.id } }
        for (c in emptyCellars) {
            dao.deleteRacksOfCellar(c.id)
            dao.deleteCellarHard(c.id)
        }
        dao.deleteMembersOf(oldId)
    }

    private fun classify(e: Throwable): BackupError {
        Log.w(TAG, "backup non riuscito", e)
        return when (e) {
            is BackupFailure -> e.error
            is SerializationException -> BackupError.Corrupted
            is java.util.zip.ZipException -> BackupError.NotABackup
            is SecurityException, is java.io.FileNotFoundException -> BackupError.CannotOpen
            // Disco pieno, database non scrivibile, errori imprevisti: la transazione è già annullata.
            else -> BackupError.Io
        }
    }

    private inline fun <T> attempt(block: () -> T): Outcome<BackupError, T> = try {
        block().asSuccess()
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: Exception) {
        classify(e).asFailure()
    }

    private fun copyLimited(input: InputStream, out: OutputStream, limit: Long) {
        val buf = ByteArray(64 * 1024)
        var total = 0L
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            total += n
            if (total > limit) throw BackupFailure(BackupError.Corrupted)
            out.write(buf, 0, n)
        }
    }

    private class CountingStream(private val out: OutputStream) : OutputStream() {
        var count = 0L
            private set

        override fun write(b: Int) { out.write(b); count++ }
        override fun write(b: ByteArray, off: Int, len: Int) { out.write(b, off, len); count += len }
        override fun flush() = out.flush()
        override fun close() = out.close()
    }

    companion object {
        const val MIME = "application/zip"
        private const val TAG = "ChevinoBackup"
        private const val MANIFEST = "manifest.json"
        private const val DATA = "data.json"
        private const val PHOTOS = "photos/"
        private const val MAX_MANIFEST = 64L * 1024
        private const val MAX_PHOTO = 32L * 1024 * 1024
        private val json = Json { ignoreUnknownKeys = true }
    }
}
