package com.ezscan.app.ui.camera

import android.graphics.Bitmap
import android.graphics.Matrix
import androidx.camera.core.ImageProxy
import com.ezscan.app.scan.DocumentDetector
import com.ezscan.app.scan.Quad
import org.opencv.android.Utils
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.Rect
import org.opencv.imgproc.Imgproc

/** A photo as the user saw it, with the page outline to cut out of it. */
data class Capture(val photo: Bitmap, val quad: Quad)

/** Looks for a page in one preview frame, in the same upright view the screen shows. */
fun detectInFrame(image: ImageProxy): Quad? {
    val plane = image.planes[0] // brightness only, which is all detection needs
    val full = Mat(image.height, image.width, CvType.CV_8UC1, plane.buffer, plane.rowStride.toLong())
    val crop = image.cropRect
    val visible = full.submat(Rect(crop.left, crop.top, crop.width(), crop.height()))
    val upright = Mat()
    try {
        when (image.imageInfo.rotationDegrees) {
            90 -> Core.rotate(visible, upright, Core.ROTATE_90_CLOCKWISE)
            180 -> Core.rotate(visible, upright, Core.ROTATE_180)
            270 -> Core.rotate(visible, upright, Core.ROTATE_90_COUNTERCLOCKWISE)
            else -> visible.copyTo(upright)
        }
        return DocumentDetector.detect(upright)
    } finally {
        upright.release()
        visible.release()
        full.release()
    }
}

/**
 * Turns a still photo into the part that was visible on screen, the right way up.
 * [shown] is the outline on screen when the shutter was pressed. The sharper photo is
 * checked again, but its outline is only used if it agrees with what the user saw.
 */
fun toCapture(image: ImageProxy, shown: Quad): Capture {
    val crop = image.cropRect
    val rotation = Matrix().apply { postRotate(image.imageInfo.rotationDegrees.toFloat()) }
    val photo = Bitmap.createBitmap(
        image.toBitmap(), crop.left, crop.top, crop.width(), crop.height(), rotation, true,
    )

    val rgba = Mat()
    val gray = Mat()
    val refined = try {
        Utils.bitmapToMat(photo, rgba)
        Imgproc.cvtColor(rgba, gray, Imgproc.COLOR_RGBA2GRAY)
        DocumentDetector.detect(gray)
    } finally {
        rgba.release()
        gray.release()
    }
    return Capture(photo, refined?.takeIf { it.isCloseTo(shown, 0.15f) } ?: shown)
}
