package com.ezscan.app.data

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorSpace
import android.graphics.ImageDecoder
import android.net.Uri
import androidx.core.graphics.createBitmap
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Loads a picture the user picked, ready to be scanned: the right way up, no bigger than
 * the app keeps, in ordinary colours and with no see-through parts.
 */
fun loadPicked(resolver: ContentResolver, uri: Uri): Bitmap {
    // ImageDecoder turns the picture according to the way the camera was held.
    val decoded = ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, uri)) { decoder, info, _ ->
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        decoder.setTargetColorSpace(ColorSpace.get(ColorSpace.Named.SRGB))
        val longest = max(info.size.width, info.size.height)
        if (longest > PHOTO_SIDE) {
            val by = PHOTO_SIDE.toFloat() / longest
            decoder.setTargetSize(
                max(1, (info.size.width * by).roundToInt()),
                max(1, (info.size.height * by).roundToInt()),
            )
        }
    }
    if (decoded.config == Bitmap.Config.ARGB_8888 && !decoded.hasAlpha()) return decoded
    // Saved as JPEG, see-through parts would turn black, so lay the picture on white.
    val solid = createBitmap(decoded.width, decoded.height)
    Canvas(solid).apply {
        drawColor(Color.WHITE)
        drawBitmap(decoded, 0f, 0f, null)
    }
    return solid
}
