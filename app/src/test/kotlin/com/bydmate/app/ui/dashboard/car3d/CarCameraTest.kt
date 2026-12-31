package com.bydmate.app.ui.dashboard.car3d

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CarCameraTest {

    /** The corners of a box as large as the car with everything open. */
    private val box = FloatArray(24) { i ->
        val corner = i / 3
        when (i % 3) {
            0 -> if (corner and 1 == 0) -1.8f else 1.8f
            1 -> if (corner and 2 == 0) -2.6f else 2.7f
            else -> if (corner and 4 == 0) 0f else 2.1f
        }
    }

    private fun onScreen(matrix: FloatArray, at: Int): FloatArray {
        val out = FloatArray(4) { row -> (0..2).map { matrix[it * 4 + row] * box[at + it] }.sum() + matrix[12 + row] }
        return floatArrayOf(out[0] / out[3], out[1] / out[3], out[2] / out[3])
    }

    @Test
    fun `from every side and in every space the whole car is in view and stands at the bottom`() {
        for (turn in -180..180 step 15) for ((width, height) in listOf(1200 to 500, 500 to 700, 300 to 200)) {
            val camera = CarCamera(turn.toFloat())
            val matrix = camera.matrix(camera.bounds(box), width, height)
            val points = (box.indices step 3).map { onScreen(matrix, it) }
            assertTrue("$turn $width", points.all { p -> p.all { it in -1.0001f..1.0001f } })
            assertEquals(-0.9f, points.minOf { it[1] }, 1e-3f)
            assertEquals("in the middle", 0f, points.minOf { it[0] } + points.maxOf { it[0] }, 1e-3f)
        }
    }

    @Test
    fun `nearer points come first`() {
        val camera = CarCamera(0f)
        val matrix = camera.matrix(camera.bounds(box), 1000, 500)
        assertTrue(onScreen(matrix, 3)[2] < onScreen(matrix, 0)[2])
    }

    @Test
    fun `from the front the left side is on the right`() {
        val camera = CarCamera(CarCamera.FROM_FRONT)
        val left = camera.bounds(floatArrayOf(0.9f, 0f, 1f))
        val right = camera.bounds(floatArrayOf(-0.9f, 0f, 1f))
        assertTrue(left.left > right.left)
    }
}
