package app.chevino.core.common

import java.io.File
import java.io.InputStream
import java.security.MessageDigest

/** SHA-256 in esadecimale minuscolo (formato dei nomi delle foto e dei controlli dei modelli). */
object Hashing {
    fun sha256(bytes: ByteArray): String = MessageDigest.getInstance(SHA_256).digest(bytes).toHex()

    fun sha256(file: File): String = file.inputStream().use(::sha256)

    fun sha256(input: InputStream): String {
        val md = MessageDigest.getInstance(SHA_256)
        val buf = ByteArray(BUFFER)
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            md.update(buf, 0, n)
        }
        return md.digest().toHex()
    }

    private fun ByteArray.toHex(): String {
        val out = CharArray(size * 2)
        forEachIndexed { i, b ->
            val v = b.toInt() and 0xff
            out[i * 2] = HEX[v ushr 4]
            out[i * 2 + 1] = HEX[v and 0x0f]
        }
        return String(out)
    }

    private const val SHA_256 = "SHA-256"
    private const val BUFFER = 256 * 1024
    private val HEX = "0123456789abcdef".toCharArray()
}
