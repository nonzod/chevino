package app.chevino.core.data.sync.wire

import app.chevino.core.model.DescriptorKind
import app.chevino.core.model.MovementReason
import app.chevino.core.model.PhotoKind
import app.chevino.core.model.WineColor
import app.chevino.core.model.WineStyle
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/*
 * Formato dei dati scambiati nel sync e salvati nei backup (versione 2).
 *
 * È un contratto con le altre installazioni dell'app: nomi, ordine dei campi e valori predefiniti
 * non si cambiano (con encodeDefaults = false un campo uguale al suo predefinito non viene scritto).
 * Il test WireFormatTest confronta la codifica con un esempio salvato. Separato dalle entità Room,
 * così lo schema del database può evolvere senza rompere la compatibilità.
 */

/** Un record sincronizzabile: id globale e timestamp HLC dell'ultima modifica (last-writer-wins). */
sealed interface WireRecord {
    val id: String
    val updatedAt: String
}

@Serializable
data class UserRecord(
    override val id: String,
    val displayName: String,
    val isSelf: Boolean,
    override val updatedAt: String,
) : WireRecord

@Serializable
data class WineRecord(
    override val id: String,
    val producer: String,
    val name: String,
    val denomination: String = "",
    val region: String = "",
    val country: String = "",
    /** Colore: la chiave resta "type", nome del vecchio campo unico (vedi LegacyWineType). */
    @SerialName("type") val color: WineColor? = null,
    val style: WineStyle? = null,
    val grapes: String = "",
    val notes: String = "",
    val mergedInto: String? = null,
    val createdBy: String,
    override val updatedAt: String,
    val deleted: Boolean = false,
) : WireRecord

@Serializable
data class VintageRecord(
    override val id: String,
    val wineId: String,
    val year: Int?,
    val createdBy: String,
    override val updatedAt: String,
    val deleted: Boolean = false,
) : WireRecord

@Serializable
data class PhotoRecord(
    override val id: String,
    val wineId: String,
    val vintageId: String?,
    val kind: PhotoKind,
    val sha256: String,
    val width: Int,
    val height: Int,
    val ocrText: String? = null,
    val createdBy: String,
    override val updatedAt: String,
    val deleted: Boolean = false,
) : WireRecord

@Serializable
data class TastingRecord(
    override val id: String,
    val vintageId: String,
    val authorId: String,
    val date: Long,
    val ratingHalves: Int,
    val review: String = "",
    val place: String = "",
    val descriptorIds: List<String> = emptyList(),
    override val updatedAt: String,
    val deleted: Boolean = false,
) : WireRecord

@Serializable
data class DescriptorRecord(
    override val id: String,
    val kind: DescriptorKind,
    val category: String,
    val labelIt: String,
    val labelEn: String,
    val predefined: Boolean,
    val createdBy: String,
    override val updatedAt: String,
    val deleted: Boolean = false,
) : WireRecord

@Serializable
data class CellarRecord(
    override val id: String,
    val name: String,
    val shared: Boolean,
    val createdBy: String,
    override val updatedAt: String,
    val deleted: Boolean = false,
) : WireRecord

@Serializable
data class MemberRecord(
    override val id: String,
    val cellarId: String,
    val userId: String,
    override val updatedAt: String,
    val deleted: Boolean = false,
) : WireRecord

@Serializable
data class MovementRecord(
    override val id: String,
    val cellarId: String,
    val vintageId: String,
    val delta: Int,
    val reason: MovementReason,
    val date: Long,
    val authorId: String,
    val note: String = "",
    val tastingId: String? = null,
    override val updatedAt: String,
    val deleted: Boolean = false,
    val unitPriceCents: Long? = null,
    val location: String? = null,
    val rackId: String? = null,
    val slotRow: Int? = null,
    val slotCol: Int? = null,
) : WireRecord

@Serializable
data class RackRecord(
    override val id: String,
    val cellarId: String,
    val name: String,
    val rows: Int,
    val cols: Int,
    val position: Int = 0,
    val createdBy: String,
    override val updatedAt: String,
    val deleted: Boolean = false,
) : WireRecord
