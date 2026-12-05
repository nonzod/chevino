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
