package com.bydmate.app.data.car

import com.bydmate.app.data.remote.DiParsData
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [32])
class CarShapeTest {

    private val root = listOf("src/main/assets", "app/src/main/assets").map(::File).first { it.isDirectory }

    @Test
    fun `a closed car is one picture`() {
        assertEquals(listOf("front"), CarShape().layers())
        assertEquals(listOf("front"), CarShape.of(car()).layers())
    }

    @Test
    fun `each door and window of the car opens its own part`() {
        assertEquals(listOf("front", "l1000"), CarShape.of(car(doors = listOf(1, 0, 0, 0))).layers())
        assertEquals(listOf("front", "r1000"), CarShape.of(car(doors = listOf(0, 1, 0, 0))).layers())
        assertEquals(listOf("front", "l0100"), CarShape.of(car(doors = listOf(0, 0, 1, 0))).layers())
        assertEquals(listOf("front", "r0100"), CarShape.of(car(doors = listOf(0, 0, 0, 1))).layers())
        assertEquals(listOf("front", "r0011", "l0021"), CarShape.of(car(windows = listOf(100, 50, 10, 100))).layers())
    }

    @Test
    fun `the trunk is seen from behind unless a door is open`() {
        assertEquals(listOf("rear"), CarShape.of(car(trunk = 1)).layers())
        assertEquals(listOf("rear", "b20"), CarShape.of(car(trunk = 1, windows = listOf(100, 100, 0, 0))).layers())
        assertEquals(listOf("trunk", "l1000"), CarShape.of(car(trunk = 1, doors = listOf(1, 0, 0, 0))).layers())
        assertEquals(listOf("trunk", "r0100"), CarShape.of(car(trunk = 1, doors = listOf(0, 0, 0, 1))).layers())
        assertTrue("a moving trunk is not closed", CarShape.of(car(trunk = 3)).trunk)
    }

    @Test
    fun `what the car does not report is drawn closed`() {
        val silent = car(listOf(null, null, null, null), listOf(null, null, null, null), null)
        assertEquals(CarShape(), CarShape.of(silent))
    }

    @Test
    fun `every state has its pictures in every colour`() {
        val names = allShapes().flatMap { it.layers() }.toSet()
        CarPictures.ALL.mapNotNull { it.model }.forEach { model ->
            val dir = File(root, "car3d/${model.car}")
            val parts = CarModelPictures.parseParts(File(dir, "parts.txt").readText())
            names.forEach { name ->
                val file = File(dir, "${model.colour}/$name.webp")
                assertTrue("missing $file", file.isFile)
                val place = parts.getValue(name)
                val whole = name in setOf("front", "trunk", "rear")
                if (!whole) assertTrue("missing mask $name", File(dir, "mask/$name.webp").isFile)
                assertTrue("$name lies outside the picture", place.left >= 0 && place.top >= 0 && place.right <= 1200 && place.bottom <= 744)
            }
            val stray = File(dir, model.colour).list()!!.map { it.removeSuffix(".webp") } - names
            assertEquals("pictures no state uses", emptyList<String>(), stray)
        }
    }

    private fun allShapes(): List<CarShape> {
        val flags = listOf(false, true)
        val sides = flags.flatMap { front ->
            flags.flatMap { rear -> Pane.entries.flatMap { a -> Pane.entries.map { b -> CarSide(front, rear, a, b) } } }
        }
        return sides.flatMap { side ->
            flags.flatMap { trunk -> listOf(CarShape(left = side, trunk = trunk), CarShape(right = side, trunk = trunk)) }
        }
    }

    private fun car(
        doors: List<Int?> = listOf(0, 0, 0, 0),
        windows: List<Int?> = listOf(0, 0, 0, 0),
        trunk: Int? = 2,
    ): DiParsData = mockk {
        every { doorFL } returns doors[0]
        every { doorFR } returns doors[1]
        every { doorRL } returns doors[2]
        every { doorRR } returns doors[3]
        every { windowFL } returns windows[0]
        every { windowFR } returns windows[1]
        every { windowRL } returns windows[2]
        every { windowRR } returns windows[3]
        every { this@mockk.trunk } returns trunk
    }
}
