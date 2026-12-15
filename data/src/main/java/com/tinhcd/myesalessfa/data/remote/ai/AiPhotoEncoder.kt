package com.tinhcd.myesalessfa.data.remote.ai

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.ByteArrayOutputStream
import java.util.Base64
import javax.inject.Inject
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * A photo as the model gets it: a JPEG no longer than [MAX_EDGE] on its long
 * side, in base64.
 *
 * The photos on the device are already compressed to 1600 px for upload. The
 * model reads facings as well at 1024, and six photos at that size are about a
 * megabyte to send instead of three, from a shop where the signal is whatever
 * it is. The file itself is not changed: it is still what gets uploaded.
 */
class AiPhotoEncoder @Inject constructor() {

    fun encode(path: String): String {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        check(bounds.outWidth > 0 && bounds.outHeight > 0) { "photo $path cannot be read" }

        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_EDGE) sample *= 2
        val decoded = checkNotNull(
            BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample }),
        ) { "photo $path cannot be read" }

        val longest = max(decoded.width, decoded.height)
        val scaled = if (longest <= MAX_EDGE) {
            decoded
        } else {
            val ratio = MAX_EDGE.toFloat() / longest
            Bitmap.createScaledBitmap(
                decoded,
                (decoded.width * ratio).roundToInt(),
                (decoded.height * ratio).roundToInt(),
                true,
            ).also { if (it !== decoded) decoded.recycle() }
        }

        val bytes = ByteArrayOutputStream().use { out ->
            scaled.compress(Bitmap.CompressFormat.JPEG, QUALITY, out)
            out.toByteArray()
        }
        scaled.recycle()
        return Base64.getEncoder().encodeToString(bytes)
    }

    private companion object {
        const val MAX_EDGE = 1024
        const val QUALITY = 80
    }
}
