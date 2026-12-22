package com.ezscan.app.scan

import android.graphics.Bitmap
import androidx.core.graphics.createBitmap
import org.opencv.android.Utils
import org.opencv.core.Core
import org.opencv.core.Mat
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import kotlin.math.max

/** How a scanned page looks. */
enum class Filter(val label: String) {
    ORIGINAL("Original"),
    ENHANCED("Enhanced"),
    BLACK_WHITE("Black & white"),
}

/** Returns [page] with [filter] applied. [page] itself is not changed. */
fun applyFilter(page: Bitmap, filter: Filter): Bitmap {
    if (filter == Filter.ORIGINAL) return page
    val rgba = Mat()
    val result = Mat()
    try {
        Utils.bitmapToMat(page, rgba)
        if (filter == Filter.ENHANCED) enhance(rgba, result) else blackAndWhite(rgba, result)
        val bitmap = createBitmap(page.width, page.height)
        Utils.matToBitmap(result, bitmap)
        return bitmap
    } finally {
        rgba.release()
        result.release()
    }
}

/** White paper, darker writing, colours kept. */
private fun enhance(rgba: Mat, result: Mat) {
    val channels = mutableListOf<Mat>()
    val blurred = Mat()
    try {
        Core.split(rgba, channels)
        // Each colour is levelled against its own paper, so the paper comes out neutral
        // white. The fourth channel is transparency and is left alone.
        channels.take(3).forEach { flatten(it) }
        Core.merge(channels, result)
        result.convertTo(result, -1, 1.3, -72.0)
        Imgproc.GaussianBlur(result, blurred, Size(0.0, 0.0), 1.5)
        Core.addWeighted(result, 1.5, blurred, -0.5, 0.0, result)
        // The steps above also changed transparency; make the page solid again.
        val solid = mutableListOf<Mat>()
        Core.split(result, solid)
        solid[3].setTo(Scalar(255.0))
        Core.merge(solid, result)
        solid.forEach { it.release() }
    } finally {
        channels.forEach { it.release() }
        blurred.release()
    }
}

private fun blackAndWhite(rgba: Mat, result: Mat) {
    val gray = Mat()
    try {
        Imgproc.cvtColor(rgba, gray, Imgproc.COLOR_RGBA2GRAY)
        flatten(gray)
        // Softens camera grain, which would otherwise turn into black specks.
        Imgproc.GaussianBlur(gray, gray, Size(0.0, 0.0), 0.8)
        // The neighbourhood each pixel is judged against grows with the page size.
        val block = max(15, max(gray.width(), gray.height()) / 60) or 1
        Imgproc.adaptiveThreshold(
            gray, result, 255.0,
            Imgproc.ADAPTIVE_THRESH_GAUSSIAN_C, Imgproc.THRESH_BINARY, block, 17.0,
        )
    } finally {
        gray.release()
    }
}

/**
 * Evens out the lighting on one channel: estimates the paper's brightness everywhere
 * (writing removed, shadows kept) and divides by it.
 */
private fun flatten(channel: Mat) {
    val small = Mat()
    val background = Mat()
    val kernel = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(7.0, 7.0))
    try {
        val scale = 600.0 / max(channel.width(), channel.height())
        Imgproc.resize(channel, small, Size(), scale, scale, Imgproc.INTER_AREA)
        Imgproc.dilate(small, small, kernel)
        Imgproc.medianBlur(small, small, 21)
        // Areas far darker than the paper aren't paper in shadow but something dark, such as
        // a table or a printed block. Without this floor they would be brightened into noise.
        val brightest = Core.minMaxLoc(small).maxVal
        Core.max(small, Scalar(brightest * 0.5), small)
        Imgproc.resize(small, background, channel.size(), 0.0, 0.0, Imgproc.INTER_LINEAR)
        Core.divide(channel, background, channel, 255.0)
    } finally {
        small.release()
        background.release()
        kernel.release()
    }
}
