package com.ezscan.app.ui

import android.graphics.BitmapFactory
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.max

/**
 * A saved picture, loaded no bigger than needed, or null until it is ready. A new
 * [revision] loads the file again, keeping the old picture on screen meanwhile.
 */
@Composable
fun rememberPicture(file: File, revision: Int, maxSide: Int): ImageBitmap? {
    val picture by produceState<ImageBitmap?>(null, file, revision, maxSide) {
        value = withContext(Dispatchers.IO) { load(file, maxSide) } ?: value
    }
    return picture
}

private fun load(file: File, maxSide: Int): ImageBitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.path, bounds)
    var sample = 1
    while (max(bounds.outWidth, bounds.outHeight) / sample > maxSide) sample *= 2
    val options = BitmapFactory.Options().apply { inSampleSize = sample }
    return BitmapFactory.decodeFile(file.path, options)?.asImageBitmap()
}
