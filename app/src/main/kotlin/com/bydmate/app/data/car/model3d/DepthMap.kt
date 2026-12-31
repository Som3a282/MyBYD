package com.bydmate.app.data.car.model3d

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

private const val CELLS = 360
private const val REACH = 3.1f
private const val SCALE = CELLS / (2 * REACH)
private const val MIDDLE = 0.8f

/** A thin part must not shade itself. */
private const val SLACK = 0.025f

/** The car seen from far away in one direction: for each cell how near the nearest surface is. */
internal class DepthMap(points: Int) {

    private val near = FloatArray(CELLS * CELLS)
    private val towards = FloatArray(AXES)
    private val across = FloatArray(AXES)
    private val up = FloatArray(AXES)
    private val seen = FloatArray(points * AXES)
    private val corner = FloatArray(AXES * AXES)

    fun look(direction: FloatArray, points: FloatArray) {
        near.fill(Float.NEGATIVE_INFINITY)
        direction.copyInto(towards)
        val (x, y, z) = direction
        // Any axis that is not nearly parallel to the direction will do.
        if (abs(z) < 0.9f) set(across, -y, x, 0f) else set(across, 0f, -z, y)
        set(up, y * across[2] - z * across[1], z * across[0] - x * across[2], x * across[1] - y * across[0])
        project(points)
    }

    private fun set(axis: FloatArray, x: Float, y: Float, z: Float) {
        val n = sqrt(x * x + y * y + z * z)
        axis[0] = x / n
        axis[1] = y / n
        axis[2] = z / n
    }

    /** Every point is needed for several faces, so where it falls on the map is worked out once. */
    private fun project(points: FloatArray) {
        val (ax, ay, az) = across
        val (ux, uy, uz) = up
        val (tx, ty, tz) = towards
        for (at in points.indices step AXES) {
            val x = points[at]
            val y = points[at + 1]
            val z = points[at + 2] - MIDDLE
            seen[at] = (ax * x + ay * y + az * z + REACH) * SCALE
            seen[at + 1] = (ux * x + uy * y + uz * z + REACH) * SCALE
            seen[at + 2] = tx * x + ty * y + tz * z
        }
    }

    fun draw(faces: IntArray, first: Int, count: Int) {
        for (face in first until first + count step AXES) {
            seen.copyInto(corner, 0, faces[face] * AXES, faces[face] * AXES + AXES)
            seen.copyInto(corner, AXES, faces[face + 1] * AXES, faces[face + 1] * AXES + AXES)
            seen.copyInto(corner, 2 * AXES, faces[face + 2] * AXES, faces[face + 2] * AXES + AXES)
            fill()
        }
    }

    private fun fill() {
        val (x0, y0, z0) = corner
        val x1 = corner[3] - x0
        val y1 = corner[4] - y0
        val x2 = corner[6] - x0
        val y2 = corner[7] - y0
        val area = x1 * y2 - x2 * y1
        if (abs(area) < 1e-9f) return
        val left = max(0, ceil(min(x0, min(corner[3], corner[6])) - 0.5f).toInt())
        val right = min(CELLS - 1, floor(max(x0, max(corner[3], corner[6])) - 0.5f).toInt())
        val low = max(0, ceil(min(y0, min(corner[4], corner[7])) - 0.5f).toInt())
        val high = min(CELLS - 1, floor(max(y0, max(corner[4], corner[7])) - 0.5f).toInt())
        for (row in low..high) {
            val py = row + 0.5f - y0
            for (column in left..right) {
                val px = column + 0.5f - x0
                val b = (px * y2 - x2 * py) / area
                val c = (x1 * py - px * y1) / area
                if (b < 0f || c < 0f || b + c > 1f) continue
                val cell = row * CELLS + column
                near[cell] = max(near[cell], z0 + b * (corner[5] - z0) + c * (corner[8] - z0))
            }
        }
    }

    /** Adds for each point the light it gets from here, and the light it would get with nothing in the way. */
    fun collect(normals: FloatArray, sums: FloatArray) {
        for (at in normals.indices step AXES) {
            val facing = towards[0] * normals[at] + towards[1] * normals[at + 1] + towards[2] * normals[at + 2]
            if (facing <= 0f) continue
            val i = at / AXES * 2
            sums[i + 1] += facing
            val column = seen[at].toInt().coerceIn(0, CELLS - 1)
            val row = seen[at + 1].toInt().coerceIn(0, CELLS - 1)
            if (near[row * CELLS + column] <= seen[at + 2] + SLACK) sums[i] += facing
        }
    }
}
