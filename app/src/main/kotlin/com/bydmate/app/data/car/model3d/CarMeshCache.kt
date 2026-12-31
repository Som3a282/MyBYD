package com.bydmate.app.data.car.model3d

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.channels.Channels
import java.nio.channels.ReadableByteChannel
import java.nio.channels.WritableByteChannel

/** Keeps the finished car on the car's own storage, so BYD's file is read only once. */
class CarMeshCache(private val folder: File) {

    val filled: Boolean get() = File(folder, NAME).isFile

    /** Null when there is none yet, it belongs to another file, or it is damaged. */
    fun read(key: String): CarMesh? {
        val file = File(folder, NAME)
        if (!file.isFile) return null
        return try {
            file.inputStream().buffered(BLOCK).use { read(DataInputStream(it), key, file.length()) }
        } catch (_: IOException) {
            null
        }
    }

    private fun read(input: DataInputStream, key: String, length: Long): CarMesh? {
        if (input.readInt() != FORMAT || input.readUTF() != key) return null
        val count = input.readInt()
        if (count !in 1..MAX_DRAWS) return null
        val draws = List(count) { draw(input) ?: return null }
        val pointBytes = input.readInt()
        val faceBytes = input.readInt()
        if (minOf(pointBytes, faceBytes) < 0 || pointBytes.toLong() + faceBytes > length) return null
        if (draws.any { (it.first.toLong() + it.count) * Int.SIZE_BYTES > faceBytes }) return null
        val channel = Channels.newChannel(input)
        val points = block(channel, pointBytes) ?: return null
        val faces = block(channel, faceBytes) ?: return null
        return if (input.readInt() == FORMAT) CarMesh(points, faces, draws) else null
    }

    private fun draw(input: DataInputStream): CarDraw? {
        val group = CarGroup.entries.getOrNull(input.readInt())
        val material = CarMaterial.entries.getOrNull(input.readInt())
        val first = input.readInt()
        val count = input.readInt()
        return if (group == null || material == null || minOf(first, count) < 0) null else CarDraw(group, material, first, count)
    }

    private fun block(channel: ReadableByteChannel, size: Int): ByteBuffer? {
        val out = CarMesh.buffer(size)
        while (out.hasRemaining()) if (channel.read(out) < 0) return null
        out.rewind()
        return out
    }

    fun write(key: String, mesh: CarMesh) {
        folder.mkdirs()
        val temporary = File(folder, "$NAME.new")
        temporary.outputStream().buffered(BLOCK).use { stream ->
            val out = DataOutputStream(stream)
            out.writeInt(FORMAT)
            out.writeUTF(key)
            out.writeInt(mesh.draws.size)
            mesh.draws.forEach {
                out.writeInt(it.group.ordinal)
                out.writeInt(it.material.ordinal)
                out.writeInt(it.first)
                out.writeInt(it.count)
            }
            out.writeInt(mesh.points.capacity())
            out.writeInt(mesh.faces.capacity())
            val channel = Channels.newChannel(out)
            listOf(mesh.points, mesh.faces).forEach { channel.writeAll(it) }
            out.writeInt(FORMAT)
        }
        if (!temporary.renameTo(File(folder, NAME))) throw IOException("could not keep the car")
    }

    private fun WritableByteChannel.writeAll(buffer: ByteBuffer) {
        val copy = buffer.duplicate()
        copy.rewind()
        while (copy.hasRemaining()) write(copy)
    }

    private companion object {
        const val NAME = "car.bin"

        /** Raise it when the plan, the materials' order or the layout changes. */
        const val FORMAT = 0x4D420002
        const val BLOCK = 1 shl 16
        const val MAX_DRAWS = 500
    }
}
