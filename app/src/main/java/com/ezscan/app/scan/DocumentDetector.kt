package com.ezscan.app.scan

import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfInt
import org.opencv.core.MatOfPoint
import org.opencv.core.MatOfPoint2f
import org.opencv.core.Point
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import kotlin.math.max
import kotlin.math.min

/**
 * Finds the outline of a sheet of paper in a grey image.
 *
 * Paper is taken to be a bright four-cornered area that stands out from what is around it.
 * Any four-sided shape is not enough: a dark table or mat has four sides too.
 */
object DocumentDetector {
    private const val WORK_SIDE = 500.0
    private const val MIN_AREA = 0.10
    private const val MAX_AREA = 0.98

    /** How much of the outline must be bright. */
    private const val MIN_FILL = 0.75

    /** How much brighter (0-255) the inside must be than the outside. */
    private const val MIN_CONTRAST = 20.0

    /** Returns null when nothing looks enough like a page. */
    fun detect(gray: Mat): Quad? {
        val scale = min(1.0, WORK_SIDE / max(gray.width(), gray.height()))
        val small = Mat()
        val bright = Mat()
        val edges = Mat()
        try {
            Imgproc.resize(gray, small, Size(), scale, scale, Imgproc.INTER_AREA)
            Imgproc.GaussianBlur(small, small, Size(5.0, 5.0), 0.0)

            // The light parts of the picture, with writing filled in and thin links broken.
            Imgproc.threshold(small, bright, 0.0, 255.0, Imgproc.THRESH_BINARY + Imgproc.THRESH_OTSU)
            morph(bright, Imgproc.MORPH_CLOSE, 9.0)
            morph(bright, Imgproc.MORPH_OPEN, 5.0)

            Imgproc.Canny(small, edges, 50.0, 150.0)
            morph(edges, Imgproc.MORPH_DILATE, 3.0)

            // Outlines from both: light areas work when the page runs off the screen,
            // edges work when the table is nearly as light as the page.
            val candidates = contours(bright, Imgproc.RETR_EXTERNAL).mapNotNull(::fourCorners) +
                contours(edges, Imgproc.RETR_LIST).mapNotNull(::simpleQuad)

            val best = candidates
                .mapNotNull { points -> score(points, small, bright)?.let { points to it } }
                .maxByOrNull { it.second }
                ?.first ?: return null

            return Quad.fromUnordered(
                best.map { Pt((it.x / small.width()).toFloat(), (it.y / small.height()).toFloat()) },
            )
        } finally {
            small.release()
            bright.release()
            edges.release()
        }
    }

    /** How page-like an outline is (bigger is better), or null if it isn't at all. */
    private fun score(points: List<Point>, gray: Mat, bright: Mat): Double? {
        val polygon = MatOfPoint(*points.toTypedArray())
        val mask = Mat.zeros(gray.size(), CvType.CV_8UC1)
        val outside = Mat()
        try {
            val fraction = Imgproc.contourArea(polygon) / (gray.width().toDouble() * gray.height())
            if (fraction <= MIN_AREA || fraction >= MAX_AREA) return null

            Imgproc.fillConvexPoly(mask, polygon, Scalar(255.0))
            val fill = Core.mean(bright, mask).`val`[0] / 255.0
            if (fill < MIN_FILL) return null

            Core.bitwise_not(mask, outside)
            val contrast = Core.mean(gray, mask).`val`[0] - Core.mean(gray, outside).`val`[0]
            if (contrast < MIN_CONTRAST) return null

            return fraction * fill * fill
        } finally {
            polygon.release()
            mask.release()
            outside.release()
        }
    }

    private fun morph(image: Mat, operation: Int, size: Double) {
        val kernel = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(size, size))
        Imgproc.morphologyEx(image, image, operation, kernel)
        kernel.release()
    }

    private fun contours(binary: Mat, mode: Int): List<List<Point>> {
        val found = ArrayList<MatOfPoint>()
        val hierarchy = Mat()
        Imgproc.findContours(binary, found, hierarchy, mode, Imgproc.CHAIN_APPROX_SIMPLE)
        hierarchy.release()
        return found.map { contour -> contour.toList().also { contour.release() } }
    }

    /** The outline's four corners if it is already a clean convex four-sided shape. */
    private fun simpleQuad(contour: List<Point>): List<Point>? {
        val approx = approximate(contour, 0.02)
        if (approx.size != 4) return null
        val polygon = MatOfPoint(*approx.toTypedArray())
        val convex = Imgproc.isContourConvex(polygon)
        polygon.release()
        return approx.takeIf { convex }
    }

    /** Wraps a rough blob (a hand or a cut-off corner) and simplifies it to four corners. */
    private fun fourCorners(contour: List<Point>): List<Point>? {
        val points = MatOfPoint(*contour.toTypedArray())
        val indices = MatOfInt()
        Imgproc.convexHull(points, indices)
        val hull = indices.toArray().map { contour[it] }
        points.release()
        indices.release()

        for (step in 2..10) {
            val approx = approximate(hull, step / 100.0)
            if (approx.size == 4) return approx
            if (approx.size < 4) return null
        }
        return null
    }

    private fun approximate(contour: List<Point>, tolerance: Double): List<Point> {
        val curve = MatOfPoint2f(*contour.toTypedArray())
        val approx = MatOfPoint2f()
        Imgproc.approxPolyDP(curve, approx, tolerance * Imgproc.arcLength(curve, true), true)
        val result = approx.toList()
        curve.release()
        approx.release()
        return result
    }
}
