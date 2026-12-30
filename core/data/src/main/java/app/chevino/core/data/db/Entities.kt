package app.chevino.core.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Fts4
import androidx.room.FtsOptions
import androidx.room.Index
import androidx.room.PrimaryKey
import app.chevino.core.model.DescriptorKind
import app.chevino.core.model.MovementReason
import app.chevino.core.model.PhotoKind
import app.chevino.core.model.WineColor
import app.chevino.core.model.WineStyle

/*
 * Schema del database (Room). Non escono da :core:data: la UI usa il modello di dominio
 * (vedi Mappers.kt) e il sync il proprio formato (sync/wire).
 *
 * Convenzione per tutte le entità sincronizzabili:
 *  - id: 32 hex casuali (Ids.newId), unici su tutti i telefoni
 *  - createdBy: userId di chi l'ha creata
 *  - updatedAt: HLC codificato (stringa ordinabile) dell'ultima modifica
 *  - deleted: tombstone; i record non si cancellano mai fisicamente, così la cancellazione si sincronizza
 */

@Entity(tableName = "users")
data class UserEntity(
    @PrimaryKey val id: String,
    val displayName: String,
    val isSelf: Boolean,
    val updatedAt: String,
    /** Ultimo sync riuscito con questo amico (dato locale, non sincronizzato). */
    val lastSyncAt: Long? = null,
)

@Entity(
    tableName = "wines",
    indices = [Index("deleted"), Index("mergedInto")],
)
data class WineEntity(
    @PrimaryKey val id: String,
    val producer: String,
    val name: String,
    val denomination: String = "",
    val region: String = "",
    val country: String = "",
    /** Colore. La colonna resta "type" (nome del vecchio campo unico, vedi LegacyWineType). */
    @ColumnInfo(name = "type") val color: WineColor? = null,
    /** Tipologia: fermo, frizzante, spumante. */
    val style: WineStyle? = null,
    val grapes: String = "",
    val notes: String = "",
    /** Se valorizzato, questo vino è un duplicato unito in un altro (redirect). */
    val mergedInto: String? = null,
    val createdBy: String,
    val updatedAt: String,
    val deleted: Boolean = false,
)

/** Indice full-text per la ricerca testuale dei vini. */
@Fts4(contentEntity = WineEntity::class, tokenizer = FtsOptions.TOKENIZER_UNICODE61)
@Entity(tableName = "wines_fts")
data class WineFts(
    val producer: String,
    val name: String,
    val denomination: String,
    val region: String,
    val grapes: String,
)

@Entity(
    tableName = "vintages",
    indices = [Index("wineId"), Index(value = ["wineId", "year"])],
)
data class VintageEntity(
    @PrimaryKey val id: String,
    val wineId: String,
    /** null = senza annata (NV). */
    val year: Int?,
    val createdBy: String,
    val updatedAt: String,
    val deleted: Boolean = false,
)

@Entity(
    tableName = "photos",
    indices = [Index("wineId"), Index("vintageId"), Index("sha256")],
)
data class PhotoEntity(
    @PrimaryKey val id: String,
    val wineId: String,
    val vintageId: String?,
    val kind: PhotoKind,
    /** Hash del file: nome del file su disco e chiave per il trasferimento nel sync. */
    val sha256: String,
    val width: Int,
    val height: Int,
    /** Testo OCR dell'etichetta (milestone 4). */
    val ocrText: String? = null,
    /** Impronta visiva: calcolata da ogni telefono per conto suo, non viaggia nel sync. Vuota = non calcolabile. */
    @ColumnInfo(typeAffinity = ColumnInfo.BLOB) val embedding: ByteArray? = null,
    val createdBy: String,
    val updatedAt: String,
    val deleted: Boolean = false,
)

@Entity(
    tableName = "tastings",
    indices = [Index("vintageId"), Index("authorId"), Index("date")],
)
data class TastingEntity(
    @PrimaryKey val id: String,
    val vintageId: String,
    /** Autore della bevuta: solo lui può modificarla. */
    val authorId: String,
    /** Giorno della bevuta (epoch day, fuso locale). */
    val date: Long,
    /** Voto in mezzi punti 2..10 (vedi [app.chevino.core.model.Rating]). */
    val ratingHalves: Int,
    val review: String = "",
    val place: String = "",
    /** Id dei descrittori (odori e sapori) scelti. */
    val descriptorIds: List<String> = emptyList(),
    val updatedAt: String,
    val deleted: Boolean = false,
)

@Entity(tableName = "descriptors", indices = [Index("kind")])
data class DescriptorEntity(
    /** Predefiniti: id stabile (es. "o.frutta.ciliegia"), uguale su tutti i telefoni. Custom: id casuale. */
    @PrimaryKey val id: String,
    val kind: DescriptorKind,
    val category: String,
    val labelIt: String,
    val labelEn: String,
    val predefined: Boolean,
    val createdBy: String,
    val updatedAt: String,
    val deleted: Boolean = false,
)

@Entity(tableName = "cellars")
data class CellarEntity(
    @PrimaryKey val id: String,
    val name: String,
    /** false = cantina personale (non esce mai dal telefono); true = condivisa con i membri. */
    val shared: Boolean,
    val createdBy: String,
    val updatedAt: String,
    val deleted: Boolean = false,
)

@Entity(tableName = "cellar_members", indices = [Index("cellarId"), Index("userId")])
data class CellarMemberEntity(
    /** Deterministico (`cellarId:userId`): due telefoni che aggiungono lo stesso membro convergono. */
    @PrimaryKey val id: String,
    val cellarId: String,
    val userId: String,
    val updatedAt: String,
    val deleted: Boolean = false,
) {
    companion object {
        fun idFor(cellarId: String, userId: String) = "$cellarId:$userId"
    }
}

/**
 * Movimento di bottiglie: la giacenza di un'annata in una cantina è la somma dei [delta].
 * Gli eventi non si sovrascrivono a vicenda, quindi nel merge basta l'unione.
 */
@Entity(
    tableName = "cellar_movements",
    indices = [Index("cellarId"), Index("vintageId"), Index("tastingId")],
)
data class CellarMovementEntity(
    @PrimaryKey val id: String,
    val cellarId: String,
    val vintageId: String,
    val delta: Int,
    val reason: MovementReason,
    /** Giorno del movimento (epoch day). */
    val date: Long,
    val authorId: String,
    val note: String = "",
    /** Se la bottiglia è stata tolta per una bevuta. */
    val tastingId: String? = null,
    val updatedAt: String,
    val deleted: Boolean = false,
    /** Prezzo pagato per ogni bottiglia, in centesimi di euro (solo per i carichi; null = non indicato). */
    val unitPriceCents: Long? = null,
    /**
     * Posizione testuale in cantina (es. "scaffale B, ripiano 3").
     * Predisposta ma non usata: la posizione grafica è [rackId] + [slotRow] + [slotCol].
     */
    val location: String? = null,
    /**
     * Casella del portabottiglie ([RackEntity]) a cui si riferisce il movimento: un carico in una
     * casella è un movimento +1, la bottiglia tolta da lì un -1. null = bottiglia senza posizione.
     */
    val rackId: String? = null,
    /** Riga della casella, da 0 (in alto). */
    val slotRow: Int? = null,
    /** Colonna della casella, da 0 (a sinistra). */
    val slotCol: Int? = null,
)

/**
 * Portabottiglie di una cantina: una griglia di [rows] × [cols] caselle, una bottiglia per casella.
 * Una cantina può averne più d'uno (ordinati per [position]) o nessuno.
 */
@Entity(tableName = "racks", indices = [Index("cellarId")])
data class RackEntity(
    @PrimaryKey val id: String,
    val cellarId: String,
    val name: String,
    val rows: Int,
    val cols: Int,
    val position: Int = 0,
    val createdBy: String,
    val updatedAt: String,
    val deleted: Boolean = false,
)

/**
 * Etichetta di un vino appena salvato, che l'AI legge in background (vedi LabelReview).
 * Riguarda solo questo telefono: non entra nel sync né nel backup.
 */
@Entity(tableName = "label_reviews")
data class LabelReviewEntity(
    @PrimaryKey val wineId: String,
    val vintageId: String,
    /** Lettura dell'OCR (JSON). */
    val original: String,
    /** Lettura dell'AI da confermare (JSON); null = ancora in coda. */
    val proposed: String? = null,
    val attempts: Int = 0,
    val createdAt: Long,
)
