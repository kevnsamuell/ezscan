package com.ezscan.app.scan

import org.opencv.core.Mat
import org.opencv.core.MatOfPoint
import org.opencv.core.MatOfPoint2f
import org.opencv.core.Point
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import kotlin.math.max
import kotlin.math.min

/** Finds the outline of a sheet of paper in a grey image. */
object DocumentDetector {
    private const val WORK_SIDE = 500.0
    private const val MIN_AREA = 0.15
    private const val MAX_AREA = 0.98

    /** Returns null when nothing looks enough like a page. */
    fun detect(gray: Mat): Quad? {
        val scale = min(1.0, WORK_SIDE / max(gray.width(), gray.height()))
        val small = Mat()
        val binary = Mat()
        try {
            Imgproc.resize(gray, small, Size(), scale, scale, Imgproc.INTER_AREA)
            Imgproc.GaussianBlur(small, small, Size(5.0, 5.0), 0.0)

            // First look for edges. If that fails, split the picture into light and dark.
            Imgproc.Canny(small, binary, 50.0, 150.0)
            val kernel = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(3.0, 3.0))
            Imgproc.dilate(binary, binary, kernel)
            kernel.release()
            largestQuad(binary)?.let { return it }

            Imgproc.threshold(small, binary, 0.0, 255.0, Imgproc.THRESH_BINARY + Imgproc.THRESH_OTSU)
            return largestQuad(binary)
        } finally {
            small.release()
            binary.release()
        }
    }

    private fun largestQuad(binary: Mat): Quad? {
        val contours = ArrayList<MatOfPoint>()
        val hierarchy = Mat()
        Imgproc.findContours(binary, contours, hierarchy, Imgproc.RETR_LIST, Imgproc.CHAIN_APPROX_SIMPLE)
        hierarchy.release()

        val imageArea = binary.width().toDouble() * binary.height()
        var best: Array<Point>? = null
        var bestArea = imageArea * MIN_AREA
        for (contour in contours) {
            val curve = MatOfPoint2f(*contour.toArray())
            val approx = MatOfPoint2f()
            Imgproc.approxPolyDP(curve, approx, 0.02 * Imgproc.arcLength(curve, true), true)
            val points = approx.toArray()
            if (points.size == 4) {
                val polygon = MatOfPoint(*points)
                val area = Imgproc.contourArea(polygon)
                if (area > bestArea && area < imageArea * MAX_AREA && Imgproc.isContourConvex(polygon)) {
                    best = points
                    bestArea = area
                }
                polygon.release()
            }
            curve.release()
            approx.release()
            contour.release()
        }

        return best?.let { points ->
            Quad.fromUnordered(
                points.map { Pt((it.x / binary.width()).toFloat(), (it.y / binary.height()).toFloat()) },
            )
        }
    }
}
