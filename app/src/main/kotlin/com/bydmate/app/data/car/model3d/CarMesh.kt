package com.bydmate.app.data.car.model3d

import java.nio.ByteBuffer
import java.nio.ByteOrder

/** One stretch of the face list with the same movement and finish. */
class CarDraw(val group: CarGroup, val material: CarMaterial, val first: Int, val count: Int)

/**
 * The whole car ready for the screen. Every point takes [STRIDE] bytes: place (3 floats), direction
 * (3 shorts) and how much light reaches it with everything closed, with the doors open and with the
 * trunk open (3 bytes, then 3 spare ones).
 */
class CarMesh(val points: ByteBuffer, val faces: ByteBuffer, val draws: List<CarDraw>) {

    val pointCount: Int get() = points.capacity() / STRIDE
    val faceCount: Int get() = faces.capacity() / Int.SIZE_BYTES / AXES

    companion object {
        const val STRIDE = 24
        const val DIRECTION_AT = 12
        const val LIGHT_AT = 18
        const val LIGHTS = 3

        fun buffer(size: Int): ByteBuffer = ByteBuffer.allocateDirect(size).order(ByteOrder.nativeOrder())
    }
}

/** Puts the parts in place and joins those that move together and look the same. */
class CarMeshBuilder {

    private class Piece(val points: FloatArray, val normals: FloatArray, val faces: IntArray)

    private val pieces = sortedMapOf<Int, MutableList<Piece>>()
    private val names = mutableSetOf<String>()

    fun add(name: String, part: PartMesh, plan: PartPlan) {
        names += name
        val points = FloatArray(part.points.size)
        val normals = FloatArray(part.normals.size)
        for (at in points.indices step AXES) {
            plan.placement.point(part.points, at, points, at)
            plan.placement.direction(part.normals, at, normals, at)
        }
        val key = plan.group.ordinal * CarMaterial.entries.size + plan.material.ordinal
        pieces.getOrPut(key) { mutableListOf() } += Piece(points, normals, faces(name, part, points))
    }

    /** The rear left door comes with a stray piece on the other side of the car. */
    private fun faces(name: String, part: PartMesh, points: FloatArray): IntArray {
        if (name != "lr_door_int") return part.faces
        val kept = part.faces.toList().chunked(AXES).filter { face -> face.all { points[it * AXES] > DOOR_INSIDE } }
        return kept.flatten().toIntArray()
    }

    fun missing(required: List<String>): List<String> = required.filterNot { it in names }

    fun build(light: (FloatArray, FloatArray, List<CarDraw>, IntArray) -> ByteArray): CarMesh {
        val all = pieces.values.flatten()
        val points = FloatArray(all.sumOf { it.points.size })
        val normals = FloatArray(points.size)
        val faces = IntArray(all.sumOf { it.faces.size })
        val draws = mutableListOf<CarDraw>()
        var point = 0
        var face = 0
        pieces.forEach { (key, group) ->
            val first = face
            group.forEach { piece ->
                piece.points.copyInto(points, point)
                piece.normals.copyInto(normals, point)
                piece.faces.forEach { faces[face++] = it + point / AXES }
                point += piece.points.size
            }
            val materials = CarMaterial.entries
            draws += CarDraw(CarGroup.entries[key / materials.size], materials[key % materials.size], first, face - first)
        }
        return pack(points, normals, faces, draws, light(points, normals, draws, faces))
    }

    private fun pack(points: FloatArray, normals: FloatArray, faces: IntArray, draws: List<CarDraw>, light: ByteArray): CarMesh {
        val out = CarMesh.buffer(points.size / AXES * CarMesh.STRIDE)
        for (at in points.indices step AXES) {
            repeat(AXES) { out.putFloat(points[at + it]) }
            val n = kotlin.math.sqrt(normals[at] * normals[at] + normals[at + 1] * normals[at + 1] + normals[at + 2] * normals[at + 2])
            repeat(AXES) { out.putShort((normals[at + it] / maxOf(n, TINY) * Short.MAX_VALUE).toInt().toShort()) }
            out.put(light, at / AXES * CarMesh.LIGHTS, CarMesh.LIGHTS)
            repeat(CarMesh.STRIDE - CarMesh.LIGHT_AT - CarMesh.LIGHTS) { out.put(0) }
        }
        val list = CarMesh.buffer(faces.size * Int.SIZE_BYTES)
        list.asIntBuffer().put(faces)
        out.rewind()
        return CarMesh(out, list, draws)
    }

    private companion object {
        const val DOOR_INSIDE = 0.5f
        const val TINY = 1e-6f
    }
}
