package app.chevino.core.data.photo

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.max
import kotlin.math.roundToInt

data class StoredPhoto(val sha256: String, val width: Int, val height: Int)

/**
 * Archivio delle foto: ogni immagine viene raddrizzata (EXIF), ridimensionata a [MAX_SIDE] px
 * e salvata come `photos/<sha256>.jpg`. Il nome per contenuto rende il trasferimento nel sync
 * semplice: basta confrontare gli hash.
 */
@Singleton
class PhotoStore @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val dir: File get() = photosDir(context).apply { mkdirs() }

    fun file(sha256: String): File = file(context, sha256)

    fun exists(sha256: String): Boolean = file(sha256).isFile

    /** File temporaneo dove la fotocamera di sistema può scrivere uno scatto. */
    fun newCaptureFile(): File = File(context.cacheDir, "captures").apply { mkdirs() }
        .let { File.createTempFile("capture_", ".jpg", it) }

    suspend fun import(uri: Uri): StoredPhoto = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri).use { BitmapFactory.decodeStream(it, null, bounds) }
        require(bounds.outWidth > 0 && bounds.outHeight > 0) { "Immagine non leggibile" }

        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_SIDE) sample *= 2
        val decoded = resolver.openInputStream(uri).use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: error("Immagine non leggibile")

        val orientation = resolver.openInputStream(uri).use { input ->
            input?.let { ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL) }
        } ?: ExifInterface.ORIENTATION_NORMAL

        val bitmap = scale(rotate(decoded, orientation))
        val bytes = ByteArrayOutputStream().use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
            out.toByteArray()
        }
        val sha = sha256(bytes)
        val target = file(sha)
        if (!target.exists()) {
            val tmp = File(dir, "$sha.tmp")
            tmp.writeBytes(bytes)
            tmp.renameTo(target)
        }
        StoredPhoto(sha, bitmap.width, bitmap.height).also { bitmap.recycle() }
    }

    /**
     * Adotta un file ricevuto da un amico, se il contenuto corrisponde davvero a [sha256].
     * Il file sorgente viene spostato o cancellato.
     */
    suspend fun adopt(sha256: String, source: File): Boolean = withContext(Dispatchers.IO) {
        try {
            val actual = source.inputStream().use { input ->
                val md = MessageDigest.getInstance("SHA-256")
                val buf = ByteArray(64 * 1024)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    md.update(buf, 0, n)
                }
                md.digest().joinToString("") { "%02x".format(it) }
            }
            if (actual != sha256) return@withContext false
            val target = file(sha256)
            if (!target.exists() && !source.renameTo(target)) source.copyTo(target, overwrite = true)
            true
        } finally {
            source.delete()
        }
    }

    private fun rotate(src: Bitmap, orientation: Int): Bitmap {
        val m = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> m.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> m.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> m.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> m.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> m.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> { m.postRotate(90f); m.postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_TRANSVERSE -> { m.postRotate(270f); m.postScale(-1f, 1f) }
            else -> return src
        }
        return Bitmap.createBitmap(src, 0, 0, src.width, src.height, m, true).also { if (it !== src) src.recycle() }
    }

    private fun scale(src: Bitmap): Bitmap {
        val longest = max(src.width, src.height)
        if (longest <= MAX_SIDE) return src
        val f = MAX_SIDE.toFloat() / longest
        return Bitmap.createScaledBitmap(src, (src.width * f).roundToInt(), (src.height * f).roundToInt(), true)
            .also { if (it !== src) src.recycle() }
    }

    companion object {
        const val MAX_SIDE = 1600

        private fun photosDir(context: Context) = File(context.filesDir, "photos")

        /** Percorso del file di una foto, utilizzabile anche dalla UI per caricarla. */
        fun file(context: Context, sha256: String): File = File(photosDir(context), "$sha256.jpg")
        const val JPEG_QUALITY = 85

        fun sha256(bytes: ByteArray): String =
            MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
    }
}
