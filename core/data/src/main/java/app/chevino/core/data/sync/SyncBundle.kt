package app.chevino.core.data.sync

import app.chevino.core.data.db.CellarEntity
import app.chevino.core.data.db.CellarMemberEntity
import app.chevino.core.data.db.CellarMovementEntity
import app.chevino.core.data.db.DescriptorEntity
import app.chevino.core.data.db.PhotoEntity
import app.chevino.core.data.db.RackEntity
import app.chevino.core.data.db.TastingEntity
import app.chevino.core.data.db.UserEntity
import app.chevino.core.data.db.VintageEntity
import app.chevino.core.data.db.WineEntity
import app.chevino.core.model.LegacyWineType
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.ByteArrayOutputStream
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/** Istantanea dei dati scambiata nel sync (e salvata nei backup). */
@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class SyncBundle(
    /** Sempre scritto: un pacchetto senza versione viene da un'app che scriveva il formato 1. */
    @EncodeDefault val formatVersion: Int = FORMAT_VERSION,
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
    /** Portabottiglie delle cantine del pacchetto (assente nei pacchetti delle versioni precedenti). */
    val racks: List<RackEntity> = emptyList(),
) {
    /** Hash delle foto (non eliminate) a cui il pacchetto fa riferimento. */
    val photoShas: Set<String> get() = photos.filter { !it.deleted }.map { it.sha256 }.toSet()

    fun toGzip(): ByteArray = ByteArrayOutputStream().use { bytes ->
        GZIPOutputStream(bytes).use { it.write(json.encodeToString(serializer(), this).toByteArray()) }
        bytes.toByteArray()
    }

    companion object {
        /** 2: il tipo del vino si divide in colore ("type") e tipologia ("style"). */
        const val FORMAT_VERSION = 2
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = false }

        fun fromGzip(data: ByteArray): SyncBundle =
            decode(GZIPInputStream(data.inputStream()).use { it.readBytes().decodeToString() })

        /** Legge un pacchetto (sync o backup), convertendo quelli scritti da versioni precedenti dell'app. */
        fun decode(text: String): SyncBundle {
            val root = json.parseToJsonElement(text).jsonObject
            val version = root["formatVersion"]?.jsonPrimitive?.intOrNull ?: 1
            require(version <= FORMAT_VERSION) { "Formato più recente dell'app: aggiorna Chevino" }
            val upgraded = if (version < 2) upgradeWineTypes(root) else root
            return json.decodeFromJsonElement(serializer(), upgraded)
        }

        /** Formato 1 → 2: il vecchio tipo unico diventa colore + tipologia (vedi [LegacyWineType]). */
        private fun upgradeWineTypes(root: JsonObject): JsonObject {
            val wines = root["wines"] as? JsonArray ?: return root
            val upgraded = wines.map { w ->
                val obj = w as? JsonObject ?: return@map w
                val (color, style) = LegacyWineType.split((obj["type"] as? JsonPrimitive)?.contentOrNull)
                JsonObject(
                    obj - "type" - "style" + listOfNotNull(
                        color?.let { "type" to JsonPrimitive(it.name) },
                        style?.let { "style" to JsonPrimitive(it.name) },
                    ),
                )
            }
            return JsonObject(root + ("wines" to JsonArray(upgraded)))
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
    val racks: Int = 0,
    val other: Int = 0,
) {
    val total: Int get() = wines + vintages + tastings + photos + cellars + movements + racks + other
}
