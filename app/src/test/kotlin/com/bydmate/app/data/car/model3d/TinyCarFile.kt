package com.bydmate.app.data.car.model3d

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Writes a model file in the same layout as the real one, in which every part is one small triangle. */
internal object TinyCarFile {

    private const val ENTRY = 24

    fun of(names: List<String>, corners: FloatArray = floatArrayOf(0f, 0f, 0f, 0.5f, 0f, 0f, 0f, 0.5f, 0f)): ByteArray {
        val part = part(corners)
        val full = names.map { "/Mesh Data/$it" } + "/Textures/ignored"
        val start = 4 + 4 + 4 + 4 + 4 + full.sumOf { it.length + 1 } + 4 + full.size * ENTRY
        val out = Writer()
        out.raw("KZBF".toByteArray())
        out.short(1).short(0).int(4).raw("tiny".toByteArray()).int(full.size)
        full.forEach { out.raw(it.toByteArray()).raw(byteArrayOf(0)) }
        out.int(full.size)
        full.indices.forEach { out.int(it).int(7).int(start + it * part.size).int(part.size).int(0).int(0) }
        repeat(full.size) { out.raw(part) }
        return out.bytes()
    }

    private fun part(corners: FloatArray): ByteArray {
        val out = Writer()
        out.int(0).int(0).int(0).int(2)
        out.int(0).int(16).int(3).int(0).int(0)
        out.int(0).int(15).int(3).int(1).int(0)
        out.int(3)
        repeat(3) { point ->
            repeat(3) { out.int(corners[point * 3 + it].toRawBits()) }
            // 0x3C00 is 1 as a 16 bit number: every point faces up.
            out.short(0).short(0).short(0x3C00).short(0)
        }
        out.int(1).int(4).int(3).int(2).short(0).short(1).short(2).short(0).int(0)
        return out.bytes()
    }

    private class Writer {
        private val out = ByteArrayOutputStream()
        fun raw(bytes: ByteArray) = apply { out.write(bytes) }
        fun int(value: Int) = raw(ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(value).array())
        fun short(value: Int) = raw(ByteBuffer.allocate(2).order(ByteOrder.LITTLE_ENDIAN).putShort(value.toShort()).array())
        fun bytes(): ByteArray = out.toByteArray()
    }
}
