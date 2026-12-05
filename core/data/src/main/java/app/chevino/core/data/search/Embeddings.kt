package app.chevino.core.data.search

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Calcola l'impronta visiva di una foto salvata (implementata con il modello di core:recognition). */
fun interface PhotoEmbedder {
    fun embed(file: File): FloatArray?
}

object Embeddings {
    fun toBytes(v: FloatArray): ByteArray =
        ByteBuffer.allocate(v.size * 4).order(ByteOrder.LITTLE_ENDIAN).apply { asFloatBuffer().put(v) }.array()

    fun fromBytes(b: ByteArray): FloatArray {
        val fb = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer()
        return FloatArray(fb.remaining()).also { fb.get(it) }
    }

    /** Per vettori già normalizzati la similarità coseno è il prodotto scalare. */
    fun cosine(a: FloatArray, b: FloatArray): Float {
        if (a.size != b.size) return 0f
        var dot = 0f
        for (i in a.indices) dot += a[i] * b[i]
        return dot
    }
}
