package app.chevino.core.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Fts4
import androidx.room.FtsOptions
import androidx.room.Index
import androidx.room.PrimaryKey
import app.chevino.core.model.DescriptorKind
import app.chevino.core.model.PhotoKind
import app.chevino.core.model.WineType

/*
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
    val type: WineType? = null,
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
    /** Embedding visivo (milestone 5). */
    @ColumnInfo(typeAffinity = ColumnInfo.BLOB) val embedding: ByteArray? = null,
    val createdBy: String,
    val updatedAt: String,
    val deleted: Boolean = false,
) {
    override fun equals(other: Any?): Boolean = other is PhotoEntity && other.id == id && other.updatedAt == updatedAt
    override fun hashCode(): Int = id.hashCode() * 31 + updatedAt.hashCode()
}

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
