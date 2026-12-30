package app.chevino.core.domain

import app.chevino.core.model.LabelReading
import app.chevino.core.model.LabelReview
import app.chevino.core.model.Cellar
import app.chevino.core.model.CellarError
import app.chevino.core.model.CellarId
import app.chevino.core.model.CellarLayout
import app.chevino.core.model.CellarMember
import app.chevino.core.model.Descriptor
import app.chevino.core.model.DescriptorCategory
import app.chevino.core.model.DescriptorKind
import app.chevino.core.model.DuplicatePair
import app.chevino.core.model.Identity
import app.chevino.core.model.ImageSource
import app.chevino.core.model.MatchScore
import app.chevino.core.model.MovementReason
import app.chevino.core.model.Outcome
import app.chevino.core.model.Photo
import app.chevino.core.model.PhotoHash
import app.chevino.core.model.PhotoId
import app.chevino.core.model.PhotoKind
import app.chevino.core.model.Price
import app.chevino.core.model.ProfileError
import app.chevino.core.model.RackId
import app.chevino.core.model.Slot
import app.chevino.core.model.Stats
import app.chevino.core.model.StockItem
import app.chevino.core.model.Tasting
import app.chevino.core.model.TastingBottle
import app.chevino.core.model.TastingDraft
import app.chevino.core.model.TastingEntry
import app.chevino.core.model.TastingError
import app.chevino.core.model.TastingId
import app.chevino.core.model.User
import app.chevino.core.model.UserId
import app.chevino.core.model.Vintage
import app.chevino.core.model.VintageId
import app.chevino.core.model.VintageStock
import app.chevino.core.model.Wine
import app.chevino.core.model.WineDraft
import app.chevino.core.model.WineError
import app.chevino.core.model.WineId
import app.chevino.core.model.WineMatcher
import app.chevino.core.model.WineSummary
import kotlinx.coroutines.flow.Flow
import java.io.File
import java.time.LocalDate

/*
 * Contratti del livello dati. Le implementazioni (Room, file, DataStore) stanno in :core:data e
 * vengono collegate con Hilt; ViewModel e casi d'uso dipendono solo da queste interfacce, quindi
 * si testano con dei finti in memoria.
 *
 * Regole comuni:
 *  - tutte le funzioni sospese sono "main-safe": spostano da sole il lavoro bloccante fuori dal main;
 *  - i flussi riemettono a ogni modifica dei dati, compresa l'adozione di un'altra identità;
 *  - gli errori previsti tornano come [Outcome.Failure], le eccezioni sono guasti.
 */

/** Esegue più scritture in una transazione: o vanno tutte a buon fine, o nessuna. */
interface TransactionRunner {
    suspend fun <T> inTransaction(block: suspend () -> T): T
}

/** Identità locale dell'utente (nessun account, nessun server). */
interface IdentityRepository {
    /** null finché l'utente non ha completato l'onboarding. */
    val identity: Flow<Identity?>

    suspend fun current(): Identity?

    /** Crea l'identità se non esiste; se esiste già aggiorna solo il nome. */
    suspend fun register(displayName: String): Outcome<ProfileError, Identity>

    suspend fun rename(displayName: String): Outcome<ProfileError, Unit>
}

interface UserRepository {
    fun observeFriends(): Flow<List<User>>

    suspend fun get(id: UserId): User?

    /** Allinea la riga "self" della tabella utenti con l'identità (serve per mostrare gli autori). */
    suspend fun syncSelf()
}

data class ScoredWine(val wine: Wine, val score: Double)

interface WineRepository {
    /** Vini attivi; con [query] non vuota, quelli che la contengono (ricerca per prefisso). */
    fun observeSummaries(query: String = ""): Flow<List<WineSummary>>

    /** null se il vino non esiste, è stato eliminato o unito a un altro. */
    fun observeWine(id: WineId): Flow<Wine?>

    fun observeVintages(wineId: WineId): Flow<List<Vintage>>

    suspend fun getWine(id: WineId): Wine?

    /** Vini già presenti che somigliano a [draft], ordinati per somiglianza. */
    suspend fun findSimilar(draft: WineDraft, limit: Int = 3, minScore: Double = 0.5): List<ScoredWine>

    /** Crea un vino se [id] è null, altrimenti lo aggiorna. */
    suspend fun saveWine(id: WineId?, draft: WineDraft): Outcome<WineError, WineId>

    suspend fun deleteWine(id: WineId)

    /** Restituisce l'annata esistente con lo stesso anno, oppure ne crea una nuova. */
    suspend fun addVintage(wineId: WineId, year: Int?): Outcome<WineError, VintageId>

    suspend fun deleteVintage(id: VintageId)

    /**
     * Cambia l'anno di un'annata (null = senza annata). Foto, bevute e bottiglie restano legate a
     * lei. [WineError.VintageExists] se lo stesso vino ha già un'annata con quell'anno.
     */
    suspend fun setVintageYear(id: VintageId, year: Int?): Outcome<WineError, Unit>
}

/** Una foto già copiata nell'archivio e analizzata, pronta da collegare a un vino. */
data class StoredPhoto(val hash: PhotoHash, val width: Int, val height: Int, val embedding: FloatArray?) {
    override fun equals(other: Any?) = other is StoredPhoto && other.hash == hash
    override fun hashCode() = hash.hashCode()
}

interface PhotoRepository {
    fun observeForWine(wineId: WineId): Flow<List<Photo>>

    /**
     * Copia l'immagine nell'archivio (raddrizzata e ridotta) e ne calcola l'impronta visiva.
     * È la parte lenta: si fa prima di aprire la transazione che collega la foto.
     */
    suspend fun store(source: ImageSource): Outcome<WineError, StoredPhoto>

    suspend fun attach(wineId: WineId, vintageId: VintageId?, kind: PhotoKind, photo: StoredPhoto, ocrText: String? = null): PhotoId

    suspend fun delete(id: PhotoId)

    /** File della foto salvata [id], se presente sul telefono. */
    suspend fun file(id: PhotoId): File?

    /**
     * Calcola le impronte visive mancanti (foto vecchie o arrivate col sync). Una sola esecuzione
     * alla volta: le chiamate concorrenti aspettano la prima. Restituisce quante ne ha calcolate.
     */
    suspend fun backfillEmbeddings(): Int
}

/** Etichette che l'AI legge in background dopo il salvataggio, una per vino, con le correzioni da confermare. */
interface LabelReviewRepository {
    fun observe(wineId: WineId): Flow<LabelReview?>

    suspend fun enqueue(wineId: WineId, vintageId: VintageId, original: LabelReading)

    /** La prossima da leggere (la più vecchia), contando il tentativo; null se la coda è vuota. */
    suspend fun claimNext(): LabelReview?

    suspend fun complete(wineId: WineId, proposed: LabelReading)

    suspend fun delete(wineId: WineId)
}

/** Percorso su disco delle foto, per mostrarle. */
fun interface PhotoFiles {
    fun file(hash: PhotoHash): File
}

interface TastingRepository {
    fun observeForWine(wineId: WineId): Flow<List<TastingEntry>>

    suspend fun get(id: TastingId): Tasting?

    suspend fun isMine(tasting: Tasting): Boolean

    /**
     * Crea (id null, con [newId] se dato) o modifica una bevuta.
     * Le bevute di altri autori non sono modificabili.
     */
    suspend fun save(id: TastingId?, draft: TastingDraft, newId: TastingId? = null): Outcome<TastingError, TastingId>

    /** Segna la bevuta come eliminata (la bottiglia la rimette in cantina chi chiama, vedi DeleteTasting). */
    suspend fun delete(id: TastingId): Outcome<TastingError, Tasting>

    /** Un id nuovo, da usare prima del salvataggio (così ritentare non crea doppioni). */
    fun newId(): TastingId
}

interface DescriptorRepository {
    fun observeAll(): Flow<List<Descriptor>>

    /** Categorie in ordine di presentazione, più quelle dei tag personalizzati. */
    suspend fun categories(): List<DescriptorCategory>

    /** Inserisce i descrittori predefiniti mancanti (idempotente). */
    suspend fun ensureSeeded()

    /** Aggiunge un tag personalizzato; null se l'etichetta è vuota. */
    suspend fun addCustom(kind: DescriptorKind, label: String): Descriptor?
}

interface CellarRepository {
    /** Cantine visibili: personali, o condivise di cui l'utente è membro. */
    fun observeCellars(): Flow<List<Cellar>>

    fun observeStock(): Flow<List<StockItem>>

    fun observeStockForWine(wineId: WineId): Flow<List<VintageStock>>

    fun observeMembers(): Flow<List<CellarMember>>

    /** Disposizione delle bottiglie nei portabottiglie, per cantina. */
    fun observeLayouts(): Flow<Map<CellarId, CellarLayout>>

    /** Crea una cantina personale se l'utente non ha nessuna cantina (primo avvio). */
    suspend fun ensureDefaultCellar(defaultName: String)

    suspend fun createCellar(name: String, shared: Boolean): Outcome<CellarError, CellarId>

    suspend fun rename(id: CellarId, name: String): Outcome<CellarError, Unit>

    suspend fun delete(id: CellarId)

    /**
     * Rende la cantina condivisa o personale. [CellarError.HasMembers] se deve diventare personale
     * ma è ancora condivisa con qualcuno.
     */
    suspend fun setShared(id: CellarId, shared: Boolean): Outcome<CellarError, Unit>

    suspend fun setMember(cellarId: CellarId, userId: UserId, member: Boolean)

    suspend fun tastingBottle(tastingId: TastingId): TastingBottle?

    /**
     * Allinea il movimento "bottiglia bevuta" di una bevuta: [cellarId] null = nessuna bottiglia tolta.
     * Se la cantina cambia, il vecchio movimento viene annullato e ne nasce uno nuovo.
     */
    suspend fun setTastingBottle(tastingId: TastingId, vintageId: VintageId, cellarId: CellarId?, date: LocalDate): Outcome<CellarError, Unit>

    suspend fun createRack(cellarId: CellarId, name: String, rows: Int, cols: Int): Outcome<CellarError, RackId>

    /** Rinomina e ridimensiona; non si può restringere oltre le bottiglie collocate. */
    suspend fun updateRack(id: RackId, name: String, rows: Int, cols: Int): Outcome<CellarError, Unit>

    /** Le bottiglie che conteneva restano in cantina, senza posizione. */
    suspend fun deleteRack(id: RackId)

    /** Carica una bottiglia per ciascuna casella di [slots] più [unplaced] senza posizione, tutto o niente. */
    suspend fun addBottles(
        cellarId: CellarId,
        vintageId: VintageId,
        slots: List<Slot>,
        unplaced: Int,
        reason: MovementReason = MovementReason.ACQUISTO,
        price: Price? = null,
        date: LocalDate = LocalDate.now(),
    ): Outcome<CellarError, Unit>

    /** Toglie una bottiglia: prima una senza posizione, poi quella collocata più di recente. */
    suspend fun removeOne(
        cellarId: CellarId,
        vintageId: VintageId,
        reason: MovementReason,
        date: LocalDate = LocalDate.now(),
    ): Outcome<CellarError, Unit>

    /** Mette in [to] (libera) una bottiglia di [vintageId] ancora senza posizione. */
    suspend fun placeBottle(cellarId: CellarId, vintageId: VintageId, to: Slot): Outcome<CellarError, Unit>

    /** Sposta la bottiglia di [vintageId] da [from] a [to] (libera); [to] null = la toglie dalla griglia. */
    suspend fun moveBottle(cellarId: CellarId, vintageId: VintageId, from: Slot, to: Slot?): Outcome<CellarError, Unit>
}

interface StatsRepository {
    suspend fun compute(onlyMine: Boolean, today: LocalDate = LocalDate.now()): Stats
}

data class SearchHit(
    val summary: WineSummary,
    val score: Float,
    val bottles: Int,
    val latestTastings: List<TastingEntry>,
)

interface SearchRepository {
    /** Indice in memoria per riconoscere i vini dalla fotocamera, ricostruito quando cambiano vini o foto. */
    fun observeMatcher(): Flow<WineMatcher>

    /** Dati da mostrare per i vini trovati, nell'ordine dei punteggi. */
    suspend fun details(scores: List<MatchScore>, tastingsForFirst: Int = 3): List<SearchHit>
}

interface DuplicatesRepository {
    suspend fun find(): List<DuplicatePair>

    /**
     * Unisce due vini: annate, foto, bevute e bottiglie finiscono in uno solo. I dati della scheda sono
     * quelli di [keep], completati con quelli di [drop] dove mancano. Restituisce il vino che resta, che
     * può avere l'id dell'uno o dell'altro; null se uno dei due non c'è più.
     */
    suspend fun merge(keep: WineId, drop: WineId): WineId?
}
