package app.chevino.core.sync

import android.Manifest
import android.os.Build
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Messaggi di controllo, inviati come payload BYTES (JSON, < 32 KB). */
@Serializable
sealed interface SyncMessage {
    @Serializable @SerialName("hello")
    data class Hello(val userId: String, val name: String, val protocol: Int = PROTOCOL_VERSION) : SyncMessage

    /** Annuncia un file in arrivo. [kind] null = tipo sconosciuto (app più recente): il file si ignora. */
    @Serializable @SerialName("file")
    data class FileMeta(val payloadId: Long, val kind: FileKind? = null, val sha256: String? = null) : SyncMessage

    /** Foto che mancano a chi scrive. Arriva a blocchi: [last] chiude l'elenco. */
    @Serializable @SerialName("need")
    data class Need(val shas: List<String>, val last: Boolean = true) : SyncMessage

    /** Foto effettivamente inviate in risposta a [Need] (le altre mancano anche al mittente). A blocchi. */
    @Serializable @SerialName("sent")
    data class Sent(val shas: List<String>, val last: Boolean = true) : SyncMessage

    @Serializable @SerialName("done")
    data object Done : SyncMessage

    @Serializable @SerialName("error")
    data class Error(val reason: String) : SyncMessage

    /** Nomi sul filo invariati rispetto alle versioni precedenti ("bundle", "photo"). */
    @Serializable
    enum class FileKind {
        @SerialName("bundle") BUNDLE,
        @SerialName("photo") PHOTO,
    }

    companion object {
        const val PROTOCOL_VERSION = 1
        /** Hash per messaggio: 300 × ~70 byte resta sotto il limite di 32 KB dei payload BYTES. */
        const val SHAS_PER_MESSAGE = 300
        val json = Json { ignoreUnknownKeys = true; coerceInputValues = true; classDiscriminator = "t" }

        fun encode(m: SyncMessage): ByteArray = json.encodeToString(serializer(), m).toByteArray()
        fun decode(bytes: ByteArray): SyncMessage = json.decodeFromString(serializer(), bytes.decodeToString())
    }
}

object SyncPermissions {
    /** Permessi da chiedere a runtime per Nearby, secondo la versione di Android. */
    fun required(sdk: Int = Build.VERSION.SDK_INT): List<String> = buildList {
        if (sdk >= 31) {
            add(Manifest.permission.BLUETOOTH_SCAN)
            add(Manifest.permission.BLUETOOTH_ADVERTISE)
            add(Manifest.permission.BLUETOOTH_CONNECT)
        }
        if (sdk >= 33) add(Manifest.permission.NEARBY_WIFI_DEVICES)
        if (sdk in 29..32) add(Manifest.permission.ACCESS_FINE_LOCATION)
        if (sdk < 29) add(Manifest.permission.ACCESS_COARSE_LOCATION)
    }
}

/** Nome con cui il telefono si annuncia: id e nome dell'utente. */
internal object EndpointName {
    private const val SEP = '|'
    fun encode(userId: String, name: String) = "$userId$SEP${name.replace(SEP, ' ')}"
    fun decode(s: String): Pair<String, String>? {
        val i = s.indexOf(SEP)
        if (i <= 0) return null
        return s.substring(0, i) to s.substring(i + 1)
    }
}
