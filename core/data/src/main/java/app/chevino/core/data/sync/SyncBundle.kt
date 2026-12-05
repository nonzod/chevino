package app.chevino.core.data.sync

import app.chevino.core.data.db.CellarEntity
import app.chevino.core.data.db.CellarMemberEntity
import app.chevino.core.data.db.CellarMovementEntity
import app.chevino.core.data.db.DescriptorEntity
import app.chevino.core.data.db.PhotoEntity
import app.chevino.core.data.db.TastingEntity
import app.chevino.core.data.db.UserEntity
import app.chevino.core.data.db.VintageEntity
import app.chevino.core.data.db.WineEntity
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.ByteArrayOutputStream
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/** Istantanea dei dati scambiata nel sync (e salvata nei backup). */
@Serializable
data class SyncBundle(
    val formatVersion: Int = FORMAT_VERSION,
    val fromUserId: String,
    val createdAt: Long,
    val users: List<UserEntity> = emptyList(),
    val wines: List<WineEntity> = emptyList(),
    val vintages: List<VintageEntity> = emptyList(),
    val photos: List<PhotoEntity> = emptyList(),
    val tastings: List<TastingEntity> = emptyList(),
    val descriptors: List<DescriptorEntity> = emptyList(),
    val cellars: List<CellarEntity> = emptyList(),
    val members: List<CellarMemberEntity> = emptyList(),
    val movements: List<CellarMovementEntity> = emptyList(),
) {
    /** Hash delle foto (non eliminate) a cui il pacchetto fa riferimento. */
    val photoShas: Set<String> get() = photos.filter { !it.deleted }.map { it.sha256 }.toSet()

    fun toGzip(): ByteArray = ByteArrayOutputStream().use { bytes ->
        GZIPOutputStream(bytes).use { it.write(json.encodeToString(serializer(), this).toByteArray()) }
        bytes.toByteArray()
    }

    companion object {
        const val FORMAT_VERSION = 1
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = false }

        fun fromGzip(data: ByteArray): SyncBundle {
            val text = GZIPInputStream(data.inputStream()).use { it.readBytes().decodeToString() }
            val bundle = json.decodeFromString(serializer(), text)
            require(bundle.formatVersion <= FORMAT_VERSION) { "Formato più recente dell'app: aggiorna Chevino" }
            return bundle
        }
    }
}

/** Quanto è cambiato applicando un pacchetto. */
data class MergeStats(
    val wines: Int = 0,
    val vintages: Int = 0,
    val tastings: Int = 0,
    val photos: Int = 0,
    val cellars: Int = 0,
    val movements: Int = 0,
    val other: Int = 0,
) {
    val total: Int get() = wines + vintages + tastings + photos + cellars + movements + other
}
