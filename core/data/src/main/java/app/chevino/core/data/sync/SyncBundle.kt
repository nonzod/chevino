package app.chevino.core.data.sync

import app.chevino.core.data.sync.wire.CellarRecord
import app.chevino.core.data.sync.wire.DescriptorRecord
import app.chevino.core.data.sync.wire.MemberRecord
import app.chevino.core.data.sync.wire.MovementRecord
import app.chevino.core.data.sync.wire.PhotoRecord
import app.chevino.core.data.sync.wire.RackRecord
import app.chevino.core.data.sync.wire.TastingRecord
import app.chevino.core.data.sync.wire.UserRecord
import app.chevino.core.data.sync.wire.VintageRecord
import app.chevino.core.data.sync.wire.WineRecord
import app.chevino.core.data.sync.wire.WireRecord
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
import java.io.InputStream
import java.io.OutputStream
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
    val users: List<UserRecord> = emptyList(),
    val wines: List<WineRecord> = emptyList(),
    val vintages: List<VintageRecord> = emptyList(),
    val photos: List<PhotoRecord> = emptyList(),
    val tastings: List<TastingRecord> = emptyList(),
    val descriptors: List<DescriptorRecord> = emptyList(),
    val cellars: List<CellarRecord> = emptyList(),
    val members: List<MemberRecord> = emptyList(),
    val movements: List<MovementRecord> = emptyList(),
    /** Portabottiglie delle cantine del pacchetto (assente nei pacchetti delle versioni precedenti). */
    val racks: List<RackRecord> = emptyList(),
) {
    /** Tutti i record, per i controlli comuni. */
    val allRecords: Sequence<WireRecord>
        get() = sequenceOf(users, wines, vintages, photos, tastings, descriptors, cellars, members, movements, racks).flatten()

    /** Hash delle foto (non eliminate) a cui il pacchetto fa riferimento. */
    val photoShas: Set<String> get() = photos.filter { !it.deleted }.map { it.sha256 }.toSet()

    fun encode(): String = json.encodeToString(serializer(), this)

    /** Scrive il pacchetto compresso in [out] senza tenerne in memoria il testo completo. */
    fun writeGzip(out: OutputStream) {
        GZIPOutputStream(out).bufferedWriter().use { w -> w.write(encode()) }
    }

    fun toGzip(): ByteArray = ByteArrayOutputStream().also(::writeGzip).toByteArray()

    companion object {
        /** 2: il tipo del vino si divide in colore ("type") e tipologia ("style"). */
        const val FORMAT_VERSION = 2
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = false }

        /** Limite al testo decompresso: un pacchetto più grande è malformato o malevolo (gzip bomb). */
        const val MAX_DECODED_BYTES = 256L * 1024 * 1024

        fun fromGzip(data: ByteArray): SyncBundle = readGzip(data.inputStream())

        fun readGzip(input: InputStream): SyncBundle =
            decode(GZIPInputStream(input).use { readLimited(it, MAX_DECODED_BYTES) }.decodeToString())

        /** Legge al massimo [limit] byte; oltre, il pacchetto è rifiutato. */
        fun readLimited(input: InputStream, limit: Long): ByteArray {
            val out = ByteArrayOutputStream()
            val buf = ByteArray(64 * 1024)
            var total = 0L
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                total += n
                if (total > limit) throw IllegalArgumentException("Pacchetto troppo grande")
                out.write(buf, 0, n)
            }
            return out.toByteArray()
        }

        /** Legge un pacchetto (sync o backup), convertendo quelli scritti da versioni precedenti dell'app. */
        fun decode(text: String): SyncBundle {
            val root = json.parseToJsonElement(text).jsonObject
            val version = root["formatVersion"]?.jsonPrimitive?.intOrNull ?: 1
            if (version > FORMAT_VERSION) throw NewerFormatException(version)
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

/** Pacchetto scritto da una versione più recente dell'app: va aggiornata questa. */
class NewerFormatException(val version: Int) : IllegalArgumentException("Formato $version più recente dell'app")
