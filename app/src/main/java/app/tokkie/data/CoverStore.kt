package app.tokkie.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import java.io.File
import java.util.UUID
import kotlin.math.max
import kotlin.math.min

/**
 * Owns every image Tokkie keeps: square track covers cut from source thumbnails and covers the user
 * picks with the photo picker. Everything lives in the app's private files dir.
 */
class CoverStore(private val context: Context) {
    val coversDir: File
        get() = File(context.filesDir, "covers").apply { mkdirs() }

    /** Center-crops [source] to a square JPEG inside the covers dir and returns its path. */
    fun importThumbnail(source: File, name: String): String? =
        runCatching {
                val bitmap = decodeSampled(source) ?: return null
                saveSquare(bitmap, File(coversDir, "track_$name.jpg"))
            }
            .getOrNull()

    /** Copies an image picked with the photo picker into app storage as a square cover. */
    fun importPicked(uri: Uri, prefix: String): String? =
        runCatching {
                val bitmap =
                    if (Build.VERSION.SDK_INT >= 28) {
                        val src = ImageDecoder.createSource(context.contentResolver, uri)
                        ImageDecoder.decodeBitmap(src) { decoder, info, _ ->
                            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                            val longest = max(info.size.width, info.size.height)
                            if (longest > MAX_SOURCE) {
                                val scale = MAX_SOURCE.toFloat() / longest
                                decoder.setTargetSize(
                                    (info.size.width * scale).toInt().coerceAtLeast(1),
                                    (info.size.height * scale).toInt().coerceAtLeast(1),
                                )
                            }
                        }
                    } else {
                        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
                    } ?: return null
                saveSquare(bitmap, File(coversDir, "${prefix}_${UUID.randomUUID()}.jpg"))
            }
            .getOrNull()

    fun delete(path: String?) {
        if (path == null) return
        val file = File(path)
        // Only ever delete files we own.
        if (file.canonicalPath.startsWith(context.filesDir.canonicalPath)) file.delete()
    }

    private fun decodeSampled(file: File): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= COVER_SIZE) sample *= 2
        return BitmapFactory.decodeFile(file.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample })
    }

    private fun saveSquare(bitmap: Bitmap, target: File): String {
        val side = min(bitmap.width, bitmap.height)
        val x = (bitmap.width - side) / 2
        val y = (bitmap.height - side) / 2
        val square = Bitmap.createBitmap(bitmap, x, y, side, side)
        val out = if (side > COVER_SIZE) Bitmap.createScaledBitmap(square, COVER_SIZE, COVER_SIZE, true) else square
        target.outputStream().use { out.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        return target.absolutePath
    }

    private companion object {
        const val COVER_SIZE = 720
        const val MAX_SOURCE = 2048
    }
}
