package com.ezscan.app.scan

import android.graphics.Bitmap
import androidx.core.graphics.createBitmap
import org.opencv.android.Utils
import org.opencv.core.Mat
import org.opencv.core.MatOfPoint2f
import org.opencv.core.Point
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc

/** Cuts the area inside [quad] out of [photo] and flattens it into a rectangle. */
fun straighten(photo: Bitmap, quad: Quad): Bitmap {
    val (width, height) = outputSize(quad, photo.width, photo.height)
    val from = MatOfPoint2f(
        *quad.corners
            .map { Point(it.x.toDouble() * photo.width, it.y.toDouble() * photo.height) }
            .toTypedArray(),
    )
    val to = MatOfPoint2f(
        Point(0.0, 0.0),
        Point(width.toDouble(), 0.0),
        Point(width.toDouble(), height.toDouble()),
        Point(0.0, height.toDouble()),
    )
    val source = Mat()
    val result = Mat()
    val transform = Imgproc.getPerspectiveTransform(from, to)
    try {
        Utils.bitmapToMat(photo, source)
        Imgproc.warpPerspective(source, result, transform, Size(width.toDouble(), height.toDouble()))
        val bitmap = createBitmap(width, height)
        Utils.matToBitmap(result, bitmap)
        return bitmap
    } finally {
        source.release()
        result.release()
        transform.release()
        from.release()
        to.release()
    }
}
