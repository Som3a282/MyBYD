package com.bydmate.app.data.car.model3d

import java.io.IOException
import java.nio.ByteBuffer

private const val HEADER = 12
private const val HALF = 15
private const val FLOAT = 16
private const val MAX_ATTRIBUTES = 16
private const val POSITION = 0
private const val NORMAL = 1
private const val ALIGN = 3

/** One kind of number stored with every point. */
private class Attribute(val type: Int, val size: Int, val meaning: Int, val index: Int, val offset: Int) {
    val width: Int get() = if (type == HALF) Short.SIZE_BYTES else Float.SIZE_BYTES
    val bytes: Int get() = size * width
}

/** Points come as one block with a fixed step, then the faces in one or more groups. */
internal fun parsePart(data: ByteBuffer): PartMesh = try {
    data.position(HEADER)
    val attributes = attributes(data)
    val step = (attributes.sumOf { it.bytes } + ALIGN) and ALIGN.inv()
    val count = data.int
    val start = data.position()
    if (count < 0 || step.toLong() * count > data.limit() - start) throw IOException("bad point count $count")
    val points = column(data, attributes.first { it.meaning == POSITION && it.index == 0 }, start, step, count)
    val normals = column(data, attributes.first { it.meaning == NORMAL && it.index == 0 }, start, step, count)
    data.position(start + step * count)
    PartMesh(points, normals, faces(data, count))
} catch (e: java.nio.BufferUnderflowException) {
    throw IOException("part ends early", e)
} catch (e: NoSuchElementException) {
    throw IOException("part has no points", e)
}

private fun attributes(data: ByteBuffer): List<Attribute> {
    val count = data.int
    if (count !in 1..MAX_ATTRIBUTES) throw IOException("bad attribute count $count")
    var offset = 0
    return List(count) {
        data.int // name
        val type = data.int
        val size = data.int
        if (type != HALF && type != FLOAT || size !in 1..4) throw IOException("unknown numbers $type x $size")
        Attribute(type, size, data.int, data.int, offset).also { offset += it.bytes }
    }
}

private fun column(data: ByteBuffer, attribute: Attribute, start: Int, step: Int, count: Int): FloatArray {
    if (attribute.size != AXES) throw IOException("expected three numbers")
    return FloatArray(count * AXES) { i ->
        val at = start + i / AXES * step + attribute.offset + i % AXES * attribute.width
        if (attribute.type == HALF) halfToFloat(data.getShort(at).toInt()) else data.getFloat(at)
    }
}

private fun faces(data: ByteBuffer, pointCount: Int): IntArray {
    val groups = data.int
    var all = IntArray(0)
    repeat(groups) {
        data.int // kind of face
        val count = data.int
        val width = data.int
        val whole = count in 0..data.remaining() && count % AXES == 0
        if (!whole || width != Short.SIZE_BYTES) throw IOException("bad faces $count")
        val group = IntArray(count) { data.short.toInt() and 0xFFFF }
        if (group.any { it >= pointCount }) throw IOException("face without a point")
        data.position((data.position() + ALIGN) and ALIGN.inv())
        data.int // material
        all += group
    }
    return all
}

/** 16 bit number to the usual 32 bit one. */
internal fun halfToFloat(half: Int): Float {
    val sign = if (half and 0x8000 != 0) -1f else 1f
    val exponent = half shr 10 and 0x1F
    val fraction = half and 0x3FF
    return sign * when (exponent) {
        0 -> fraction / 16_777_216f
        0x1F -> Float.NaN
        else -> Float.fromBits((exponent + 112 shl 23) or (fraction shl 13))
    }
}
