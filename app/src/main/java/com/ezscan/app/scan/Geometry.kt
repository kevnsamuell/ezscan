package com.ezscan.app.scan

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** A point as fractions of an image: (0,0) is its top left, (1,1) its bottom right. */
data class Pt(val x: Float, val y: Float)

/** The four corners of a page. */
data class Quad(val topLeft: Pt, val topRight: Pt, val bottomRight: Pt, val bottomLeft: Pt) {
    val corners: List<Pt> get() = listOf(topLeft, topRight, bottomRight, bottomLeft)

    /** This quad with corner number [index] (in [corners] order) moved to [point]. */
    fun withCorner(index: Int, point: Pt): Quad {
        val c = corners.toMutableList().also { it[index] = point }
        return Quad(c[0], c[1], c[2], c[3])
    }

    /** False if the sides cross or fold inwards, which can't be flattened into a page. */
    fun isConvex(): Boolean = (0..3).all { i ->
        val a = corners[i]
        val b = corners[(i + 1) % 4]
        val c = corners[(i + 2) % 4]
        (b.x - a.x) * (c.y - b.y) - (b.y - a.y) * (c.x - b.x) > 0.0005f
    }

    /** Moves this quad part of the way towards [other], to stop the outline jittering. */
    fun towards(other: Quad, amount: Float): Quad {
        fun mix(a: Pt, b: Pt) = Pt(a.x + (b.x - a.x) * amount, a.y + (b.y - a.y) * amount)
        return Quad(
            mix(topLeft, other.topLeft),
            mix(topRight, other.topRight),
            mix(bottomRight, other.bottomRight),
            mix(bottomLeft, other.bottomLeft),
        )
    }

    /** True when every corner is within [tolerance] of the matching corner of [other]. */
    fun isCloseTo(other: Quad, tolerance: Float): Boolean =
        corners.zip(other.corners).all { (a, b) ->
            abs(a.x - b.x) <= tolerance && abs(a.y - b.y) <= tolerance
        }

    companion object {
        /** The frame shown when no page is found. */
        val DEFAULT = Quad(Pt(0.08f, 0.08f), Pt(0.92f, 0.08f), Pt(0.92f, 0.92f), Pt(0.08f, 0.92f))

        /** The whole image. */
        val FULL = Quad(Pt(0f, 0f), Pt(1f, 0f), Pt(1f, 1f), Pt(0f, 1f))

        /** Puts four points in any order into top-left, top-right, bottom-right, bottom-left. */
        fun fromUnordered(points: List<Pt>): Quad {
            require(points.size == 4)
            val cx = points.map { it.x }.average().toFloat()
            val cy = points.map { it.y }.average().toFloat()
            // Sorting by angle goes clockwise on screen (y points down).
            val clockwise = points.sortedBy { atan2(it.y - cy, it.x - cx) }
            val start = clockwise.indices.minBy { clockwise[it].x + clockwise[it].y }
            val c = List(4) { clockwise[(start + it) % 4] }
            return Quad(c[0], c[1], c[2], c[3])
        }
    }
}

/** The camera's focal length as a share of the picture's longer side, for a phone's main camera. */
private const val TYPICAL_FOCAL = 0.75f

/**
 * Width divided by height of the real, flat rectangle that appears as [quad] in a picture of
 * [width] x [height]. A page seen at an angle looks shorter than it is, so the lengths of its
 * edges in the picture are not enough. This follows Zhang and He, "Whiteboard scanning and
 * image enhancement" (2007): perspective itself tells how far the page is tilted.
 */
fun trueAspect(quad: Quad, width: Int, height: Int): Float {
    // Corners in pixels, measured from the middle of the picture.
    fun corner(p: Pt) = doubleArrayOf((p.x - 0.5) * width, (p.y - 0.5) * height, 1.0)
    fun cross(a: DoubleArray, b: DoubleArray) = doubleArrayOf(
        a[1] * b[2] - a[2] * b[1],
        a[2] * b[0] - a[0] * b[2],
        a[0] * b[1] - a[1] * b[0],
    )
    fun dot(a: DoubleArray, b: DoubleArray) = a[0] * b[0] + a[1] * b[1] + a[2] * b[2]

    val m1 = corner(quad.topLeft)
    val m2 = corner(quad.topRight)
    val m3 = corner(quad.bottomLeft)
    val m4 = corner(quad.bottomRight)
    val k2 = dot(cross(m1, m4), m3) / dot(cross(m2, m4), m3)
    val k3 = dot(cross(m1, m4), m2) / dot(cross(m3, m4), m2)
    val across = DoubleArray(3) { k2 * m2[it] - m1[it] }
    val down = DoubleArray(3) { k3 * m3[it] - m1[it] }

    // The focal length can be worked out from the picture only when both pairs of edges
    // visibly converge. Otherwise, or if the answer is implausible, assume a typical one.
    val longSide = max(width, height).toDouble()
    var focalSquared = (TYPICAL_FOCAL * longSide).let { it * it }
    if (abs(across[2]) > 0.05 && abs(down[2]) > 0.05) {
        val found = -(across[0] * down[0] + across[1] * down[1]) / (across[2] * down[2])
        if (found > 0 && sqrt(found) in 0.5 * longSide..1.5 * longSide) focalSquared = found
    }
    fun length(v: DoubleArray) = sqrt((v[0] * v[0] + v[1] * v[1]) / focalSquared + v[2] * v[2])
    return (length(across) / length(down)).toFloat()
}

/**
 * Pixel size of the straightened page cut out of an image of [width] x [height]. It has the
 * page's true proportions, is at least as detailed as the longest edges in the picture, and
 * is capped so the longer side is at most [maxSide].
 */
fun outputSize(quad: Quad, width: Int, height: Int, maxSide: Int = 3840): Pair<Int, Int> {
    fun length(a: Pt, b: Pt) = hypot((a.x - b.x) * width, (a.y - b.y) * height)
    var w = max(length(quad.topLeft, quad.topRight), length(quad.bottomLeft, quad.bottomRight))
    var h = max(length(quad.topLeft, quad.bottomLeft), length(quad.topRight, quad.bottomRight))
    val aspect = trueAspect(quad, width, height)
    // A correction far beyond what tilting can cause means the corners aren't a real rectangle.
    if (aspect / (w / h) in 0.4f..2.5f) {
        if (w / h < aspect) w = h * aspect else h = w / aspect
    }
    val scale = min(1f, maxSide / max(w, h))
    return max(1, (w * scale).roundToInt()) to max(1, (h * scale).roundToInt())
}
