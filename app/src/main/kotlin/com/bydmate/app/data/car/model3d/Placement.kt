package com.bydmate.app.data.car.model3d

import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

private const val ROW = 4
private const val CELLS = 12

/** Where a part sits: turn, size and move, as three rows of four numbers. */
class Placement(val cells: FloatArray) {

    operator fun times(other: Placement): Placement = Placement(
        FloatArray(CELLS) { i ->
            val row = i / ROW * ROW
            val column = i % ROW
            var sum = if (column == AXES) cells[row + AXES] else 0f
            for (k in 0 until AXES) sum += cells[row + k] * other.cells[k * ROW + column]
            sum
        },
    )

    fun point(from: FloatArray, at: Int, to: FloatArray, into: Int) = apply(from, at, to, into, 1f)

    fun direction(from: FloatArray, at: Int, to: FloatArray, into: Int) = apply(from, at, to, into, 0f)

    private fun apply(from: FloatArray, at: Int, to: FloatArray, into: Int, move: Float) {
        val x = from[at]
        val y = from[at + 1]
        val z = from[at + 2]
        for (r in 0 until AXES) {
            val c = r * ROW
            to[into + r] = cells[c] * x + cells[c + 1] * y + cells[c + 2] * z + cells[c + AXES] * move
        }
    }

    companion object {
        val NONE = move(0f, 0f, 0f)

        fun move(x: Float, y: Float, z: Float) = Placement(floatArrayOf(1f, 0f, 0f, x, 0f, 1f, 0f, y, 0f, 0f, 1f, z))

        fun size(by: Float) = Placement(floatArrayOf(by, 0f, 0f, 0f, 0f, by, 0f, 0f, 0f, 0f, by, 0f))

        /** Turn by [degrees] around the axis ([x], [y], [z]) through the origin. */
        fun turn(degrees: Float, x: Float, y: Float, z: Float): Placement {
            val angle = Math.toRadians(degrees.toDouble())
            val c = cos(angle).toFloat()
            val s = sin(angle).toFloat()
            val n = sqrt(x * x + y * y + z * z)
            val a = x / n
            val b = y / n
            val d = z / n
            val t = 1 - c
            return Placement(
                floatArrayOf(
                    t * a * a + c, t * a * b - s * d, t * a * d + s * b, 0f,
                    t * a * b + s * d, t * b * b + c, t * b * d - s * a, 0f,
                    t * a * d - s * b, t * b * d + s * a, t * d * d + c, 0f,
                ),
            )
        }

        /** Turn around an axis that goes through [pivot], such as a hinge. */
        fun hinge(pivot: FloatArray, degrees: Float, axis: FloatArray): Placement =
            move(pivot[0], pivot[1], pivot[2]) * turn(degrees, axis[0], axis[1], axis[2]) * move(-pivot[0], -pivot[1], -pivot[2])
    }
}
