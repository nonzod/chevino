package app.chevino.core.data.repo

import android.net.Uri
import app.chevino.core.data.ChangeClock
import app.chevino.core.data.db.FtsQuery
import app.chevino.core.data.db.PhotoEntity
import app.chevino.core.data.db.VintageEntity
import app.chevino.core.data.db.WineDao
import app.chevino.core.data.db.WineEntity
import app.chevino.core.data.db.WineSummary
import app.chevino.core.data.photo.PhotoStore
import app.chevino.core.data.search.Embeddings
import app.chevino.core.data.search.PhotoEmbedder
import app.chevino.core.model.Ids
import app.chevino.core.model.PhotoKind
import app.chevino.core.model.WineColor
import app.chevino.core.model.WineStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/** Campi modificabili di un vino (creazione o modifica). */
data class WineDraft(
    val producer: String = "",
    val name: String = "",
    val denomination: String = "",
    val region: String = "",
    val country: String = "",
    /** Obbligatorio nei form (vedi [isComplete]); null solo per i vini senza colore salvati prima. */
    val color: WineColor? = null,
    /** Obbligatoria nei form; i vini nuovi partono da fermo. */
    val style: WineStyle? = WineStyle.FERMO,
    val grapes: String = "",
    val notes: String = "",
) {
    val isValid: Boolean get() = producer.isNotBlank() || name.isNotBlank()

    /** Nome valido, colore e tipologia scelti: quello che chiedono i form. */
    val isComplete: Boolean get() = isValid && color != null && style != null

    fun normalized() = copy(
        producer = producer.clean(), name = name.clean(), denomination = denomination.clean(),
        region = region.clean(), country = country.clean(), grapes = grapes.clean(), notes = notes.trim(),
    )

    companion object {
        fun of(w: WineEntity) = WineDraft(w.producer, w.name, w.denomination, w.region, w.country, w.color, w.style, w.grapes, w.notes)
        private fun String.clean() = trim().replace(Regex("\\s+"), " ")
    }
}

@Singleton
class WineRepository @Inject constructor(
    private val dao: WineDao,
    private val clock: ChangeClock,
    private val photos: PhotoStore,
    private val embedder: PhotoEmbedder,
) {
    fun observeSummaries(query: String = ""): Flow<List<WineSummary>> {
        if (query.isBlank()) return dao.observeSummaries()
        val match = FtsQuery.from(query) ?: return flowOf(emptyList())
        return dao.observeSearch(match)
    }

    fun observeWine(id: String): Flow<WineEntity?> = dao.observe(id)
    fun observeVintages(wineId: String): Flow<List<VintageEntity>> = dao.observeVintages(wineId)
    fun observePhotos(wineId: String): Flow<List<PhotoEntity>> = dao.observePhotos(wineId)

    suspend fun getWine(id: String): WineEntity? = dao.get(id)

    /**
     * Vini già presenti che somigliano a [draft] (es. appena riconosciuto da un'etichetta),
     * ordinati per somiglianza. Somiglianza = quota di parole del vino ritrovate nella bozza.
     */
    suspend fun findSimilar(draft: WineDraft, limit: Int = 3, minScore: Double = 0.5): List<Pair<WineEntity, Double>> {
        val text = listOf(draft.producer, draft.name, draft.denomination).joinToString(" ")
        val match = FtsQuery.anyOf(text) ?: return emptyList()
        val wanted = FtsQuery.tokens(text).filter { it.length >= 3 }.toSet()
        return dao.searchOnce(match)
            .map { w -> w to similarity(wanted, w) }
            .filter { it.second >= minScore }
            .sortedByDescending { it.second }
            .take(limit)
    }

    private fun similarity(wanted: Set<String>, w: WineEntity): Double {
        val own = FtsQuery.tokens("${w.producer} ${w.name}").filter { it.length >= 3 }.toSet()
        if (own.isEmpty()) return 0.0
        val hit = own.count { it in wanted }
        // Denominazione uguale: piccolo bonus (stesso vino, produttori diversi restano distinti).
        val denomBonus = if (w.denomination.isNotBlank() && FtsQuery.tokens(w.denomination).all { it in wanted }) 0.1 else 0.0
        return hit.toDouble() / own.size + denomBonus
    }
    suspend fun getVintage(id: String): VintageEntity? = dao.getVintage(id)

    /** Crea un vino se [id] è null, altrimenti lo aggiorna. Restituisce l'id. */
    suspend fun saveWine(id: String?, draft: WineDraft): String {
        val d = draft.normalized()
        require(d.isValid) { "Serve almeno produttore o nome" }
        val now = clock.next()
        val existing = id?.let { dao.get(it) }
        val wine = existing?.copy(
            producer = d.producer, name = d.name, denomination = d.denomination, region = d.region,
            country = d.country, color = d.color, style = d.style, grapes = d.grapes, notes = d.notes, updatedAt = now,
        ) ?: WineEntity(
            id = Ids.newId(), producer = d.producer, name = d.name, denomination = d.denomination,
            region = d.region, country = d.country, color = d.color, style = d.style, grapes = d.grapes, notes = d.notes,
            createdBy = clock.selfId(), updatedAt = now,
        )
        dao.upsert(wine)
        return wine.id
    }

    suspend fun deleteWine(id: String) {
        val wine = dao.get(id) ?: return
        dao.upsert(wine.copy(deleted = true, updatedAt = clock.next()))
    }

    /** Restituisce l'annata esistente con lo stesso anno, oppure ne crea una nuova. */
    suspend fun addVintage(wineId: String, year: Int?): String {
        year?.let { require(it in MIN_YEAR..MAX_YEAR) { "Annata non valida: $it" } }
        dao.findVintage(wineId, year)?.let { return it.id }
        val v = VintageEntity(Ids.newId(), wineId, year, clock.selfId(), clock.next())
        dao.upsertVintage(v)
        return v.id
    }

    suspend fun deleteVintage(id: String) {
        val v = dao.getVintage(id) ?: return
        dao.upsertVintage(v.copy(deleted = true, updatedAt = clock.next()))
    }

    suspend fun addPhoto(wineId: String, vintageId: String?, kind: PhotoKind, uri: Uri, ocrText: String? = null): String {
        val stored = photos.import(uri)
        val p = PhotoEntity(
            id = Ids.newId(), wineId = wineId, vintageId = vintageId, kind = kind,
            sha256 = stored.sha256, width = stored.width, height = stored.height,
            ocrText = ocrText?.takeIf { it.isNotBlank() },
            embedding = runCatching { embedder.embed(photos.file(stored.sha256)) }.getOrNull()?.let(Embeddings::toBytes),
            createdBy = clock.selfId(), updatedAt = clock.next(),
        )
        dao.upsertPhoto(p)
        return p.id
    }

    /** File della foto salvata [id], se presente. */
    suspend fun photoFile(id: String): java.io.File? = dao.getPhoto(id)?.let { photos.file(it.sha256) }?.takeIf { it.isFile }

    suspend fun deletePhoto(id: String) {
        val p = dao.getPhoto(id) ?: return
        dao.upsertPhoto(p.copy(deleted = true, updatedAt = clock.next()))
    }

    /**
     * Calcola le impronte visive mancanti (foto vecchie o arrivate col sync).
     * Restituisce quante ne ha calcolate.
     */
    suspend fun backfillEmbeddings(): Int = withContext(Dispatchers.Default) {
        var done = 0
        while (true) {
            val batch = dao.photosMissingEmbedding(20)
            if (batch.isEmpty()) break
            var progressed = false
            for (p in batch) {
                val file = photos.file(p.sha256)
                // File non ancora arrivato (sync in corso): verrà ripreso al prossimo giro.
                if (!file.isFile) continue
                val v = runCatching { embedder.embed(file) }.getOrNull() ?: FloatArray(0)
                dao.setEmbedding(p.id, Embeddings.toBytes(v))
                done++
                progressed = true
            }
            if (!progressed) break
        }
        done
    }

    companion object {
        const val MIN_YEAR = 1800
        const val MAX_YEAR = 2100
    }
}
