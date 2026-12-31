package com.bydmate.app.data.car.model3d

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * Checks the reader against a real model file when the owner has one: set CAR_MODEL_FILE to its path.
 * The file belongs to BYD and must never be added to this project, so elsewhere the test is skipped.
 */
class RealCarFileTest {

    private val file = System.getenv("CAR_MODEL_FILE")?.let(::File)

    @Test
    fun `the whole file is read and the car has its real size`() {
        assumeTrue(file?.isFile == true)
        var parts = 0
        var points = 0
        var faces = 0
        file!!.inputStream().buffered().use { input ->
            KzbReader(input).readParts({ true }) { _, part ->
                parts++
                points += part.pointCount
                faces += part.faces.size / AXES
            }
        }
        assertEquals(listOf(161, 288_887, 290_903), listOf(parts, points, faces))

        val began = System.nanoTime()
        val mesh = file.inputStream().buffered().use(CarMeshSource::assemble)
        println("assembled ${mesh.pointCount} points, ${mesh.draws.size} draws in ${(System.nanoTime() - began) / 1_000_000} ms")
        val low = FloatArray(AXES) { Float.MAX_VALUE }
        val high = FloatArray(AXES) { -Float.MAX_VALUE }
        for (i in 0 until mesh.pointCount) repeat(AXES) {
            val v = mesh.points.getFloat(i * CarMesh.STRIDE + it * Float.SIZE_BYTES)
            low[it] = minOf(low[it], v)
            high[it] = maxOf(high[it], v)
        }
        println("from ${low.toList()} to ${high.toList()}")
        assertEquals("length", 4.83f, high[1] - low[1], 0.1f)
        assertEquals("width with mirrors", 2.16f, high[0] - low[0], 0.05f)
        assertTrue("stands on the ground", low[2] in -0.02f..0.02f)
        System.getenv("CAR_MODEL_OUT")?.let { CarMeshCache(File(it)).write("test", mesh) }
    }
}
