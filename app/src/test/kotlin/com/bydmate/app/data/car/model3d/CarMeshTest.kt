package com.bydmate.app.data.car.model3d

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

class CarMeshTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val whole = TinyCarFile.of(Sealion06Recipe.REQUIRED)

    private fun assemble(file: ByteArray) = CarMeshSource.assemble(file.inputStream())

    @Test
    fun `reads points, directions and faces of the wanted parts only`() {
        val seen = mutableMapOf<String, PartMesh>()
        KzbReader(TinyCarFile.of(listOf("a", "b", "c")).inputStream()).readParts({ it != "b" }) { name, part -> seen[name] = part }
        assertEquals(setOf("a", "c"), seen.keys)
        val part = seen.getValue("c")
        assertArrayEquals(floatArrayOf(0f, 0f, 0f, 0.5f, 0f, 0f, 0f, 0.5f, 0f), part.points, 0f)
        assertArrayEquals(floatArrayOf(0f, 0f, 1f, 0f, 0f, 1f, 0f, 0f, 1f), part.normals, 0f)
        assertArrayEquals(intArrayOf(0, 1, 2), part.faces)
    }

    @Test
    fun `16 bit numbers`() {
        assertEquals(1f, halfToFloat(0x3C00), 0f)
        assertEquals(-2f, halfToFloat(0xC000), 0f)
        assertEquals(0f, halfToFloat(0), 0f)
        assertEquals(65504f, halfToFloat(0x7BFF), 0f)
    }

    @Test
    fun `a complete file becomes a car`() {
        val mesh = assemble(whole)
        assertEquals(Sealion06Recipe.REQUIRED.size * 3, mesh.pointCount)
        assertEquals(Sealion06Recipe.REQUIRED.size, mesh.faceCount)
        assertEquals(mesh.faceCount * 3, mesh.draws.sumOf { it.count })
    }

    @Test
    fun `a car without one of its doors is refused`() {
        val file = TinyCarFile.of(Sealion06Recipe.REQUIRED - "lf_door_ext_CarPaint")
        val error = assertThrows(IOException::class.java) { assemble(file) }
        assertEquals("parts missing: [lf_door_ext_CarPaint]", error.message)
    }

    @Test
    fun `a file cut off anywhere is refused`() {
        for (length in listOf(0, 3, 10, 200, whole.size / 2, whole.size * 3 / 4)) {
            assertThrows("cut at $length", IOException::class.java) { assemble(whole.copyOf(length)) }
        }
    }

    @Test
    fun `a file of something else is refused`() {
        assertThrows(IOException::class.java) { assemble(ByteArray(5000) { 0x7F }) }
        assertThrows(IOException::class.java) { assemble("KZBF".toByteArray() + ByteArray(5000) { 0x7F }) }
    }

    @Test
    fun `the kept car is the same and belongs to its file`() {
        val cache = CarMeshCache(folder.root)
        assertNull(cache.read("one"))
        val mesh = assemble(whole)
        cache.write("one", mesh)
        val kept = cache.read("one")!!
        assertEquals(mesh.points, kept.points)
        assertEquals(mesh.faces, kept.faces)
        assertEquals(mesh.draws.map { listOf(it.group, it.material, it.first, it.count) }, kept.draws.map { listOf(it.group, it.material, it.first, it.count) })
        assertNull("a newer file of BYD's", cache.read("two"))
        cache.write("two", mesh)
        assertNotNull(cache.read("two"))
        assertEquals("no leftovers", listOf("car.bin"), folder.root.list()!!.toList())
    }

    @Test
    fun `a damaged kept car is not used`() {
        val cache = CarMeshCache(folder.root)
        cache.write("one", assemble(whole))
        val file = File(folder.root, "car.bin")
        val bytes = file.readBytes()
        for (length in listOf(0, 5, 20, bytes.size / 2, bytes.size - 1)) {
            file.writeBytes(bytes.copyOf(length))
            assertNull("cut at $length", cache.read("one"))
        }
    }
}
