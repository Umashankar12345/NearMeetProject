package com.nearmeet.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Cover photos are stored inside Firestore (no Firebase Storage, which needs a paid plan), so
 * they must fit well under the 1 MiB document limit. [compressForUpload] shrinks a picked photo to
 * at most [MAX_SIDE_PX] on its longest side and [TARGET_BYTES] as JPEG.
 */
object ImageUtils {
    const val MAX_SIDE_PX = 1280
    const val TARGET_BYTES = 250 * 1024
    /** Hard cap, mirrored in firestore.rules. */
    const val MAX_BYTES = 700 * 1024

    class ImageTooLargeException : IllegalStateException("Image could not be compressed enough")

    suspend fun compressForUpload(context: Context, uri: Uri): ByteArray = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver

        // 1. Read the size only, then decode at a power-of-two sample that's still >= MAX_SIDE_PX.
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri).use { BitmapFactory.decodeStream(it, null, bounds) }
        require(bounds.outWidth > 0 && bounds.outHeight > 0) { "Not an image" }
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_SIDE_PX) sample *= 2
        val decoded = resolver.openInputStream(uri).use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: error("Could not decode image")

        // 2. Apply the camera's EXIF rotation, then scale to MAX_SIDE_PX.
        val orientation = runCatching {
            resolver.openInputStream(uri).use { ExifInterface(it!!).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL) }
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
        var bitmap = rotate(decoded, orientation)
        bitmap = scaleDown(bitmap, MAX_SIDE_PX)

        // 3. Lower JPEG quality, then size, until it fits.
        repeat(4) {
            for (quality in intArrayOf(80, 70, 60, 50)) {
                val bytes = encode(bitmap, quality)
                if (bytes.size <= TARGET_BYTES) return@withContext bytes
            }
            bitmap = scaleDown(bitmap, (max(bitmap.width, bitmap.height) * 0.75).roundToInt())
        }
        val last = encode(bitmap, 50)
        if (last.size > MAX_BYTES) throw ImageTooLargeException()
        last
    }

    private fun encode(bitmap: Bitmap, quality: Int): ByteArray =
        ByteArrayOutputStream().use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
            out.toByteArray()
        }

    private fun scaleDown(bitmap: Bitmap, maxSide: Int): Bitmap {
        val longest = max(bitmap.width, bitmap.height)
        if (longest <= maxSide) return bitmap
        val f = maxSide.toFloat() / longest
        return Bitmap.createScaledBitmap(bitmap, (bitmap.width * f).roundToInt(), (bitmap.height * f).roundToInt(), true)
    }

    private fun rotate(bitmap: Bitmap, orientation: Int): Bitmap {
        val degrees = when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> return bitmap
        }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, Matrix().apply { postRotate(degrees) }, true)
    }
}
