package app.chevino.core.model

import java.security.SecureRandom

/** Generatore di identificativi casuali, unici a livello globale (128 bit, esadecimale). */
object Ids {
    private val random = SecureRandom()
    private val HEX = "0123456789abcdef".toCharArray()

    /** 32 caratteri esadecimali = 128 bit casuali. */
    fun newId(): String {
        val bytes = ByteArray(16).also(random::nextBytes)
        val out = CharArray(32)
        bytes.forEachIndexed { i, b ->
            val v = b.toInt() and 0xff
            out[i * 2] = HEX[v ushr 4]
            out[i * 2 + 1] = HEX[v and 0x0f]
        }
        return String(out)
    }

    fun isValid(id: String): Boolean = id.length == 32 && id.all { it in '0'..'9' || it in 'a'..'f' }
}

/*
 * Identificativi tipizzati: a costo zero in esecuzione (value class), impediscono di passare l'id di
 * un'annata dove serve quello di una cantina. Il formato resta la stringa salvata nel database e
 * scambiata nel sync: nessuna validazione qui, i dati in arrivo si controllano al confine (merge).
 */

@JvmInline value class UserId(val value: String) { override fun toString() = value }
@JvmInline value class WineId(val value: String) { override fun toString() = value }
@JvmInline value class VintageId(val value: String) { override fun toString() = value }
@JvmInline value class PhotoId(val value: String) { override fun toString() = value }
@JvmInline value class TastingId(val value: String) { override fun toString() = value }
@JvmInline value class DescriptorId(val value: String) { override fun toString() = value }
@JvmInline value class CellarId(val value: String) { override fun toString() = value }
@JvmInline value class RackId(val value: String) { override fun toString() = value }

/** Hash SHA-256 (64 caratteri esadecimali) del file di una foto: nome su disco e chiave del sync. */
@JvmInline
value class PhotoHash(val hex: String) {
    override fun toString() = hex

    companion object {
        private val FORMAT = Regex("[0-9a-f]{64}")
        fun isValid(hex: String): Boolean = FORMAT.matches(hex)
    }
}
