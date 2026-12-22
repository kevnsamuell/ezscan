package com.ezscan.app.ui.camera

import android.graphics.Bitmap
import android.graphics.Matrix
import androidx.camera.core.ImageProxy
import androidx.compose.ui.graphics.ImageBitmap
import com.ezscan.app.scan.DocumentDetector
import com.ezscan.app.scan.Quad
import org.opencv.android.Utils
import org.opencv.core.Mat
import org.opencv.imgproc.Imgproc

/** A photo as the user saw it, with the page outline to cut out of it. */
data class Capture(val photo: Bitmap, val quad: Quad)

/**
 * One camera frame and the outline found in it. The two are shown together, so the
 * outline can't drift away from the picture it belongs to.
 */
data class LiveFrame(val picture: ImageBitmap, val page: Quad?)

/** The frame as an upright picture. */
fun uprightPicture(image: ImageProxy): Bitmap {
    val crop = image.cropRect
    val rotation = Matrix().apply { postRotate(image.imageInfo.rotationDegrees.toFloat()) }
    return Bitmap.createBitmap(
        image.toBitmap(), crop.left, crop.top, crop.width(), crop.height(), rotation, true,
    )
}

/** Looks for a page in a picture. */
fun findPage(picture: Bitmap): Quad? {
    val rgba = Mat()
    val gray = Mat()
    try {
        Utils.bitmapToMat(picture, rgba)
        Imgproc.cvtColor(rgba, gray, Imgproc.COLOR_RGBA2GRAY)
        return DocumentDetector.detect(gray)
    } finally {
        rgba.release()
        gray.release()
    }
}

/**
 * Turns a still photo into an upright picture with the outline to cut out of it.
 * [shown] is the outline on screen when the shutter was pressed. The sharper photo is
 * checked again, but its outline is only used if it agrees with what the user saw.
 */
fun toCapture(image: ImageProxy, shown: Quad): Capture {
    val photo = uprightPicture(image)
    return Capture(photo, findPage(photo)?.takeIf { it.isCloseTo(shown, 0.15f) } ?: shown)
}
