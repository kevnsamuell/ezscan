package com.ezscan.app.scan

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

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

/**
 * Pixel size of the straightened page cut out of an image of [width] x [height], using the
 * longer of each pair of opposite edges, capped so the longer side is at most [maxSide].
 */
fun outputSize(quad: Quad, width: Int, height: Int, maxSide: Int = 3000): Pair<Int, Int> {
    fun length(a: Pt, b: Pt) = hypot((a.x - b.x) * width, (a.y - b.y) * height)
    val w = max(length(quad.topLeft, quad.topRight), length(quad.bottomLeft, quad.bottomRight))
    val h = max(length(quad.topLeft, quad.bottomLeft), length(quad.topRight, quad.bottomRight))
    val scale = min(1f, maxSide / max(w, h))
    return max(1, (w * scale).roundToInt()) to max(1, (h * scale).roundToInt())
}
