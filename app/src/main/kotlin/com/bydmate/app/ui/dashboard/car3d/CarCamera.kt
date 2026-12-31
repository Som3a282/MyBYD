package com.bydmate.app.ui.dashboard.car3d

import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** The edges of what has to be in view, seen from the camera: tangents of the angles to its axis. */
internal class Bounds(val left: Float, val low: Float, val right: Float, val high: Float)

/** Walks around the car at [turn] degrees (0 is its left side) and looks at its middle. */
internal class CarCamera(turn: Float) {

    val eye: FloatArray = floatArrayOf(
        DISTANCE * cos(Math.toRadians(turn.toDouble())).toFloat(),
        DISTANCE * sin(Math.toRadians(turn.toDouble())).toFloat(),
        HEIGHT,
    )
    private val ahead = unit(TARGET[0] - eye[0], TARGET[1] - eye[1], TARGET[2] - eye[2])
    private val right = hypot(ahead[0], ahead[1]).let { floatArrayOf(ahead[1] / it, -ahead[0] / it, 0f) }
    private val up = floatArrayOf(
        right[1] * ahead[2] - right[2] * ahead[1],
        right[2] * ahead[0] - right[0] * ahead[2],
        right[0] * ahead[1] - right[1] * ahead[0],
    )

    /** What [points] (x, y, z one after the other) take up in the view. */
    fun bounds(points: FloatArray): Bounds {
        var left = Float.MAX_VALUE
        var low = Float.MAX_VALUE
        var far = -Float.MAX_VALUE
        var high = -Float.MAX_VALUE
        for (at in points.indices step 3) {
            val depth = along(ahead, points, at)
            val x = along(right, points, at) / depth
            val y = along(up, points, at) / depth
            left = min(left, x)
            low = min(low, y)
            far = maxOf(far, x)
            high = maxOf(high, y)
        }
        return Bounds(left, low, far, high)
    }

    private fun along(axis: FloatArray, p: FloatArray, at: Int) =
        axis[0] * (p[at] - eye[0]) + axis[1] * (p[at + 1] - eye[1]) + axis[2] * (p[at + 2] - eye[2])

    fun distanceTo(x: Float, y: Float, z: Float): Float =
        sqrt((x - eye[0]) * (x - eye[0]) + (y - eye[1]) * (y - eye[1]) + (z - eye[2]) * (z - eye[2]))

    /**
     * The matrix for OpenGL (column after column) that fits [bounds] into [width] x [height] pixels,
     * in the middle and standing on the lower edge, with a little room left for the shadow.
     */
    fun matrix(bounds: Bounds, width: Int, height: Int): FloatArray {
        val zoom = min(width * SIDE_ROOM / (bounds.right - bounds.left), height * (1f - GROUND_ROOM - TOP_ROOM) / (bounds.high - bounds.low))
        val sx = 2f * zoom / width
        val sy = 2f * zoom / height
        val cx = -(bounds.left + bounds.right) / 2f * sx
        val cy = -bounds.low * sy - 1f + 2f * GROUND_ROOM
        val depth = (FAR + NEAR) / (FAR - NEAR)
        val out = FloatArray(MATRIX)
        val at = floatArrayOf(-eye[0], -eye[1], -eye[2])
        for (c in 0..3) {
            val r = if (c < 3) right[c] else dot(right, at)
            val u = if (c < 3) up[c] else dot(up, at)
            val a = if (c < 3) ahead[c] else dot(ahead, at)
            out[c * 4] = sx * r + cx * a
            out[c * 4 + 1] = sy * u + cy * a
            out[c * 4 + 2] = depth * a - if (c == 3) 2f * FAR * NEAR / (FAR - NEAR) else 0f
            out[c * 4 + 3] = a
        }
        return out
    }

    companion object {
        /** The places the pictures of the car are taken from. */
        const val FROM_FRONT = -53.8f
        const val FROM_BEHIND = 61.6f
        private const val DISTANCE = 10.8f
        private const val HEIGHT = 3.7f
        private const val NEAR = 4f
        private const val FAR = 22f
        private const val MATRIX = 16
        private const val SIDE_ROOM = 0.93f

        /** The outline is thinned out and may miss the very highest point. */
        private const val TOP_ROOM = 0.02f
        private const val GROUND_ROOM = 0.05f
        private val TARGET = floatArrayOf(0.1f, 0f, 0.86f)

        private fun dot(a: FloatArray, b: FloatArray) = a[0] * b[0] + a[1] * b[1] + a[2] * b[2]

        private fun unit(x: Float, y: Float, z: Float): FloatArray {
            val n = sqrt(x * x + y * y + z * z)
            return floatArrayOf(x / n, y / n, z / n)
        }
    }
}
