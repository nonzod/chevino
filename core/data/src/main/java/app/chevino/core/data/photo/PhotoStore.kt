package app.chevino.core.data.photo

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import app.chevino.core.common.Hashing
import app.chevino.core.common.Images
import app.chevino.core.common.IoDispatcher
import app.chevino.core.domain.PhotoFiles
import app.chevino.core.model.PhotoHash
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/** Una foto appena archiviata. */
data class ArchivedPhoto(val hash: PhotoHash, val width: Int, val height: Int)

/**
 * Archivio delle foto: ogni immagine viene raddrizzata (EXIF), ridimensionata a [MAX_SIDE] px
 * e salvata come `photos/<sha256>.jpg`. Il nome per contenuto rende il trasferimento nel sync
 * semplice: basta confrontare gli hash. Tutte le scritture passano da un file temporaneo unico
 * e una rinomina, così un file con il nome di un hash è sempre completo.
 */
@Singleton
class PhotoStore @Inject constructor(
    @ApplicationContext private val context: Context,
    @IoDispatcher private val io: CoroutineDispatcher,
) : PhotoFiles {
    private val dir: File get() = File(context.filesDir, DIR).apply { mkdirs() }

    override fun file(hash: PhotoHash): File = File(dir, "${hash.hex}.jpg")

    fun file(sha256: String): File = file(PhotoHash(sha256))

    fun exists(sha256: String): Boolean = file(sha256).isFile

    /** Importa un'immagine; null se non è leggibile. */
    suspend fun import(uri: Uri): ArchivedPhoto? = withContext(io) {
        val resolver = context.contentResolver
        val bitmap = Images.decode(MAX_SIDE) { resolver.openInputStream(uri) } ?: return@withContext null
        try {
            val bytes = ByteArrayOutputStream().use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
                out.toByteArray()
            }
            val hash = PhotoHash(Hashing.sha256(bytes))
            val target = file(hash)
            if (!target.isFile) {
                val tmp = File.createTempFile("import-", ".tmp", dir)
                tmp.writeBytes(bytes)
                moveInto(tmp, target)
            }
            ArchivedPhoto(hash, bitmap.width, bitmap.height)
        } finally {
            bitmap.recycle()
        }
    }

    /**
     * Adotta un file ricevuto (sync, backup), se il contenuto corrisponde davvero a [sha256].
     * Il file sorgente viene spostato o cancellato.
     */
    suspend fun adopt(sha256: String, source: File): Boolean = withContext(io) {
        try {
            if (!PhotoHash.isValid(sha256) || Hashing.sha256(source) != sha256) return@withContext false
            val target = file(sha256)
            if (!target.isFile) moveInto(source, target)
            true
        } finally {
            source.delete()
        }
    }

    /** Sposta [tmp] su [target]; se un altro ha già scritto lo stesso contenuto, va bene così. */
    private fun moveInto(tmp: File, target: File) {
        if (tmp.renameTo(target) || target.isFile) {
            tmp.delete()
            return
        }
        val copy = File.createTempFile("copy-", ".tmp", dir)
        try {
            tmp.copyTo(copy, overwrite = true)
            check(copy.renameTo(target) || target.isFile) { "Impossibile salvare la foto" }
        } finally {
            copy.delete()
            tmp.delete()
        }
    }

    companion object {
        const val MAX_SIDE = 1600
        const val JPEG_QUALITY = 85
        private const val DIR = "photos"
    }
}
