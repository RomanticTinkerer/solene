package com.solene.app.data.datastore

import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import com.solene.app.data.crypto.DataLock
import com.solene.app.data.crypto.writeSealed
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import kotlin.math.max

/** The profile photo lives in app-private storage, sealed, so the picked original can be deleted. Not in backups. */
fun profilePhotoFile(context: Context) = File(context.filesDir, "profile_photo.jpg")

/** Long side of the saved photo in px. The header shows it at about 100dp. */
private const val PHOTO_MAX_SIDE = 512

/** Largest power-of-two sample size that keeps [longSide] at or above [target], so decoding stays small. */
internal fun photoSampleSize(longSide: Int, target: Int): Int {
    var sample = 1
    while (longSide / (sample * 2) >= target) sample *= 2
    return sample
}

/**
 * Copies a picked image into [dest] as an upright JPEG, at most 512px on the long side, sealed with [lock].
 * Blocking, so call it off the main thread. Returns the saved bitmap, or null when the image can't be read.
 */
suspend fun saveProfilePhoto(resolver: ContentResolver, uri: Uri, dest: File, lock: DataLock): Bitmap? {
    fun <T> read(block: (InputStream) -> T): T? = resolver.openInputStream(uri)?.use(block)

    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    read { BitmapFactory.decodeStream(it, null, bounds) }
    val longSide = max(bounds.outWidth, bounds.outHeight)
    if (longSide <= 0) return null
    val options = BitmapFactory.Options().apply { inSampleSize = photoSampleSize(longSide, PHOTO_MAX_SIDE) }
    val decoded = read { BitmapFactory.decodeStream(it, null, options) } ?: return null

    val orientation = runCatching {
        read { ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL) }
    }.getOrNull() ?: ExifInterface.ORIENTATION_NORMAL
    val matrix = exifMatrix(orientation)
    val scale = PHOTO_MAX_SIDE.toFloat() / max(decoded.width, decoded.height)
    if (scale < 1f) matrix.postScale(scale, scale)
    val upright = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)

    val jpeg = ByteArrayOutputStream()
    if (!upright.compress(Bitmap.CompressFormat.JPEG, 90, jpeg)) return null
    // Written next to it first, so a failed write never leaves half a photo behind.
    lock.writeSealed(dest, jpeg.toByteArray())
    return upright
}

/** Same mapping Glide uses for the EXIF orientation tag. */
private fun exifMatrix(orientation: Int) = Matrix().apply {
    when (orientation) {
        ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> postScale(-1f, 1f)
        ExifInterface.ORIENTATION_ROTATE_180 -> postRotate(180f)
        ExifInterface.ORIENTATION_FLIP_VERTICAL -> postScale(1f, -1f)
        ExifInterface.ORIENTATION_TRANSPOSE -> { postRotate(90f); postScale(-1f, 1f) }
        ExifInterface.ORIENTATION_ROTATE_90 -> postRotate(90f)
        ExifInterface.ORIENTATION_TRANSVERSE -> { postRotate(-90f); postScale(-1f, 1f) }
        ExifInterface.ORIENTATION_ROTATE_270 -> postRotate(270f)
    }
}
