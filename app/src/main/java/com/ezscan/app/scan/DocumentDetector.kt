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
import kotlin.math.pow
import kotlin.math.roundToInt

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

    /** Points checked along each side of an outline. */
    private const val SAMPLES = 60

    /**
     * Light/dark split levels to try, relative to the automatic one. A lower level keeps a
     * shadowed part of the page; a higher one separates the page from a lamp's reflection.
     */
    private val LEVELS = doubleArrayOf(0.7, 1.0, 1.25)

    /** Returns null when nothing looks enough like a page. */
    fun detect(gray: Mat): Quad? {
        val scale = min(1.0, WORK_SIDE / max(gray.width(), gray.height()))
        val small = Mat()
        val bright = Mat()
        val other = Mat()
        val edges = Mat()
        val faintEdges = Mat()
        try {
            Imgproc.resize(gray, small, Size(), scale, scale, Imgproc.INTER_AREA)
            Imgproc.GaussianBlur(small, small, Size(5.0, 5.0), 0.0)

            val automatic = Imgproc.threshold(
                small, bright, 0.0, 255.0, Imgproc.THRESH_BINARY + Imgproc.THRESH_OTSU,
            )
            clean(bright)

            // Outlines from light areas work when the page runs off the screen.
            val candidates = ArrayList<List<Point>>()
            for (level in LEVELS) {
                Imgproc.threshold(small, other, automatic * level, 255.0, Imgproc.THRESH_BINARY)
                clean(other)
                contours(other, Imgproc.RETR_EXTERNAL).mapNotNullTo(candidates, ::fourCorners)
            }
            // Outlines from edges work when the table is nearly as light as the page.
            Imgproc.Canny(small, edges, 50.0, 150.0)
            morph(edges, Imgproc.MORPH_DILATE, 3.0)
            contours(edges, Imgproc.RETR_LIST).mapNotNullTo(candidates, ::simpleQuad)

            // Fainter edges, only used to check how well an outline follows the picture.
            Imgproc.Canny(small, faintEdges, 20.0, 60.0)
            morph(faintEdges, Imgproc.MORPH_DILATE, 5.0)
            val edgePixels = ByteArray(faintEdges.width() * faintEdges.height())
            faintEdges.get(0, 0, edgePixels)

            val best = candidates
                .mapNotNull { points ->
                    score(points, small, bright, edgePixels)?.let { points to it }
                }
                .maxByOrNull { it.second }
                ?.first ?: return null

            return Quad.fromUnordered(
                best.map { Pt((it.x / small.width()).toFloat(), (it.y / small.height()).toFloat()) },
            )
        } finally {
            small.release()
            bright.release()
            other.release()
            edges.release()
            faintEdges.release()
        }
    }

    /** Fills in writing and breaks thin links between light areas. */
    private fun clean(binary: Mat) {
        morph(binary, Imgproc.MORPH_CLOSE, 9.0)
        morph(binary, Imgproc.MORPH_OPEN, 5.0)
    }

    /** How page-like an outline is (bigger is better), or null if it isn't at all. */
    private fun score(points: List<Point>, gray: Mat, bright: Mat, edges: ByteArray): Double? {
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

            // A side that cuts across the page lies on no edge, so it costs a lot.
            return fraction * fill * edgeSupport(points, edges, gray.width(), gray.height()).pow(3)
        } finally {
            polygon.release()
            mask.release()
            outside.release()
        }
    }

    /** Share of the outline that lies on edges. Sides along the picture's border count half. */
    private fun edgeSupport(points: List<Point>, edges: ByteArray, width: Int, height: Int): Double {
        var total = 0.0
        for (side in points.indices) {
            val from = points[side]
            val to = points[(side + 1) % points.size]
            for (step in 0 until SAMPLES) {
                val along = step / (SAMPLES - 1.0)
                val x = (from.x + (to.x - from.x) * along).roundToInt().coerceIn(0, width - 1)
                val y = (from.y + (to.y - from.y) * along).roundToInt().coerceIn(0, height - 1)
                total += when {
                    x <= 2 || y <= 2 || x >= width - 3 || y >= height - 3 -> 0.5
                    edges[y * width + x] != 0.toByte() -> 1.0
                    else -> 0.0
                }
            }
        }
        return total / (SAMPLES * points.size)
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
