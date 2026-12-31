package com.bydmate.app.data.car.model3d

import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** The shape of one part as the file holds it: three numbers per point and three points per face. */
class PartMesh(val points: FloatArray, val normals: FloatArray, val faces: IntArray) {
    val pointCount: Int get() = points.size / AXES
}

/**
 * Reads the shapes out of a model file (kzb) in one pass from start to end, so the large file is never
 * in memory as a whole. The list of contents comes first in the file; everything else is skipped.
 */
class KzbReader(private val input: InputStream) {

    private class Entry(val name: String, val offset: Int, val size: Int)

    private var position = 0

    /** Hands over every part whose name [wanted] accepts, in the order of the file. */
    fun readParts(wanted: (String) -> Boolean, take: (String, PartMesh) -> Unit) {
        contents()
            .filter { it.name.startsWith(MESHES) && wanted(it.name.removePrefix(MESHES)) }
            .sortedBy { it.offset }
            .forEach { entry ->
                skipTo(entry.offset)
                take(entry.name.removePrefix(MESHES), parsePart(ByteBuffer.wrap(bytes(entry.size)).order(ByteOrder.LITTLE_ENDIAN)))
            }
    }

    private fun contents(): List<Entry> {
        expect(String(bytes(MAGIC.length), Charsets.US_ASCII) == MAGIC, "not a model file")
        skipTo(VERSION_END)
        bytes(checkedSize(int()))
        val count = checkedCount(int())
        val names = List(count) { text() }
        expect(int() == count, "contents do not match")
        val table = ByteBuffer.wrap(bytes(count * ENTRY_BYTES)).order(ByteOrder.LITTLE_ENDIAN)
        return List(count) { i ->
            val at = i * ENTRY_BYTES
            val name = names.getOrNull(table.getInt(at)) ?: throw IOException("unknown name")
            Entry(name, table.getInt(at + ENTRY_OFFSET), table.getInt(at + ENTRY_SIZE))
        }
    }

    private fun text(): String {
        val out = java.io.ByteArrayOutputStream()
        while (out.size() < MAX_NAME) {
            val byte = input.read()
            if (byte < 0) throw EOFException("file ends at $position")
            position++
            if (byte == 0) return out.toString("UTF-8")
            out.write(byte)
        }
        throw IOException("name too long")
    }

    private fun int(): Int = ByteBuffer.wrap(bytes(Int.SIZE_BYTES)).order(ByteOrder.LITTLE_ENDIAN).int

    private fun bytes(size: Int): ByteArray {
        val out = ByteArray(checkedSize(size))
        var done = 0
        while (done < size) {
            val got = input.read(out, done, size - done)
            if (got < 0) throw EOFException("file ends at ${position + done}")
            done += got
        }
        position += size
        return out
    }

    private fun skipTo(offset: Int) {
        if (offset < position) throw IOException("parts overlap")
        while (position < offset) position += bytesToSkip(offset - position)
    }

    private fun bytesToSkip(left: Int): Int {
        val skipped = input.skip(left.toLong()).toInt()
        if (skipped > 0) return skipped
        if (input.read() < 0) throw EOFException("file ends at $position")
        return 1
    }

    private companion object {
        const val MAGIC = "KZBF"
        const val MESHES = "/Mesh Data/"
        const val VERSION_END = 8
        const val ENTRY_BYTES = 24
        const val ENTRY_OFFSET = 8
        const val ENTRY_SIZE = 12
        const val MAX_NAME = 4096
    }
}

internal const val AXES = 3
private const val MAX_BLOCK = 32_000_000
private const val MAX_COUNT = 100_000

private fun expect(right: Boolean, otherwise: String) {
    if (!right) throw IOException(otherwise)
}

private fun checkedSize(size: Int): Int = if (size in 0..MAX_BLOCK) size else throw IOException("bad size $size")

private fun checkedCount(count: Int): Int = if (count in 0..MAX_COUNT) count else throw IOException("bad count $count")
