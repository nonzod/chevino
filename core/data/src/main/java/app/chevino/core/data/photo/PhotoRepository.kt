package app.chevino.core.data.photo

import android.net.Uri
import android.util.Log
import app.chevino.core.common.DefaultDispatcher
import app.chevino.core.common.runCatchingCancellable
import app.chevino.core.data.ChangeClock
import app.chevino.core.data.db.PhotoEntity
import app.chevino.core.data.db.WineDao
import app.chevino.core.data.db.toDomain
import app.chevino.core.domain.PhotoRepository
import app.chevino.core.domain.StoredPhoto
import app.chevino.core.model.Embeddings
import app.chevino.core.model.Ids
import app.chevino.core.model.ImageSource
import app.chevino.core.model.Outcome
import app.chevino.core.model.Photo
import app.chevino.core.model.PhotoId
import app.chevino.core.model.PhotoKind
import app.chevino.core.model.VintageId
import app.chevino.core.model.WineError
import app.chevino.core.model.WineId
import app.chevino.core.model.asFailure
import app.chevino.core.model.asSuccess
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/** Impronta visiva di una foto salvata (modello di :core:recognition). Bloccante. */
fun interface PhotoEmbedder {
    fun embed(file: File): FloatArray?
}

@Singleton
class PhotoRepositoryImpl @Inject constructor(
    private val dao: WineDao,
    private val store: PhotoStore,
    private val embedder: PhotoEmbedder,
    private val clock: ChangeClock,
    @DefaultDispatcher private val compute: CoroutineDispatcher,
) : PhotoRepository {
    private val backfillLock = Mutex()

    override fun observeForWine(wineId: WineId): Flow<List<Photo>> =
        dao.observePhotos(wineId.value).map { list -> list.map { it.toDomain() } }

    override suspend fun store(source: ImageSource): Outcome<WineError, StoredPhoto> {
        val archived = runCatchingCancellable { store.import(Uri.parse(source.uri)) }
            .onFailure { Log.w(TAG, "foto non importata", it) }
            .getOrNull() ?: return WineError.UnreadablePhoto.asFailure()
        return StoredPhoto(archived.hash, archived.width, archived.height, embed(store.file(archived.hash))).asSuccess()
    }

    override suspend fun attach(wineId: WineId, vintageId: VintageId?, kind: PhotoKind, photo: StoredPhoto, ocrText: String?): PhotoId {
        val p = PhotoEntity(
            id = Ids.newId(), wineId = wineId.value, vintageId = vintageId?.value, kind = kind,
            sha256 = photo.hash.hex, width = photo.width, height = photo.height,
            ocrText = ocrText?.takeIf { it.isNotBlank() },
            embedding = photo.embedding?.let(Embeddings::toBytes),
            createdBy = clock.selfId(), updatedAt = clock.next(),
        )
        dao.upsertPhoto(p)
        return PhotoId(p.id)
    }

    override suspend fun delete(id: PhotoId) {
        val p = dao.getPhoto(id.value) ?: return
        dao.upsertPhoto(p.copy(deleted = true, updatedAt = clock.next()))
    }

    override suspend fun file(id: PhotoId): File? = dao.getPhoto(id.value)?.let { store.file(it.sha256) }?.takeIf { it.isFile }

    override suspend fun backfillEmbeddings(): Int = backfillLock.withLock {
        var done = 0
        var after = ""
        while (true) {
            val batch = dao.photosMissingEmbedding(after, BATCH)
            if (batch.isEmpty()) break
            after = batch.last().id
            for (p in batch) {
                val file = store.file(p.sha256)
                // File non ancora arrivato (sync in corso): verrà ripreso al prossimo giro.
                if (!file.isFile) continue
                val result = runCatchingCancellable { embedOrThrow(file) }
                if (result.isFailure) {
                    // Errore temporaneo (memoria, modello): si riprova al prossimo giro.
                    Log.w(TAG, "impronta non calcolata per ${p.id}", result.exceptionOrNull())
                    continue
                }
                // Vettore vuoto = immagine non analizzabile: non si riprova a ogni avvio.
                dao.setEmbedding(p.id, Embeddings.toBytes(result.getOrNull() ?: FloatArray(0)))
                done++
            }
        }
        done
    }

    /** Impronta calcolata fuori dal main; null se non riesce (la foto resta valida). */
    private suspend fun embed(file: File): FloatArray? =
        runCatchingCancellable { embedOrThrow(file) }.onFailure { Log.w(TAG, "impronta non calcolata", it) }.getOrNull()

    private suspend fun embedOrThrow(file: File): FloatArray? = withContext(compute) { embedder.embed(file) }

    private companion object {
        const val TAG = "ChevinoPhotos"
        const val BATCH = 20
    }
}
