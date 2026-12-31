package com.bydmate.app.data.car.model3d

import java.util.concurrent.Callable
import java.util.concurrent.Executors
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

private const val DIRECTIONS = 48
private const val LOWEST = -0.35f
private const val THREADS = 4
private const val SUMS = 2
private const val BASE_LIGHT = 0.02f
private const val FULL = 255f

/**
 * Works out once how much light reaches each point: from many directions the car is drawn as a depth
 * map, and a point counts as lit when nothing solid is in front of it. Glass lets light through.
 */
internal object CarLight {

    fun bake(points: FloatArray, normals: FloatArray, draws: List<CarDraw>, faces: IntArray): ByteArray {
        val out = ByteArray(points.size / AXES * CarMesh.LIGHTS)
        val solid = draws.filterNot { it.material.letsLightIn }
        listOf(CarPose.CLOSED, CarPose.DOORS, CarPose.TRUNK).forEachIndexed { index, pose ->
            val at = points.copyOf()
            val facing = normals.copyOf()
            draws.forEach { pose(it, pose, faces, points to normals, at to facing) }
            val lit = shares(at, facing, solid, faces)
            lit.forEachIndexed { i, share -> out[i * CarMesh.LIGHTS + index] = (share * FULL).toInt().toByte() }
        }
        return out
    }

    private fun pose(draw: CarDraw, pose: CarPose, faces: IntArray, from: Pair<FloatArray, FloatArray>, to: Pair<FloatArray, FloatArray>) {
        if (pose[draw.group.carrier] == 0f) return
        val placement = pose.placement(draw.group)
        for (i in draw.first until draw.first + draw.count) {
            val at = faces[i] * AXES
            placement.point(from.first, at, to.first, at)
            placement.direction(from.second, at, to.second, at)
        }
    }

    private fun shares(points: FloatArray, normals: FloatArray, solid: List<CarDraw>, faces: IntArray): FloatArray {
        val pool = Executors.newFixedThreadPool(THREADS)
        try {
            val parts = (0 until THREADS).map { worker ->
                pool.submit(
                    Callable {
                        val map = DepthMap(points.size / AXES)
                        val sums = FloatArray(points.size / AXES * SUMS)
                        for (d in worker until DIRECTIONS step THREADS) {
                            map.look(direction(d), points)
                            solid.forEach { map.draw(faces, it.first, it.count) }
                            map.collect(normals, sums)
                        }
                        sums
                    },
                )
            }.map { it.get() }
            return FloatArray(points.size / AXES) { i ->
                val lit = parts.sumOf { it[i * SUMS].toDouble() }.toFloat()
                val all = parts.sumOf { it[i * SUMS + 1].toDouble() }.toFloat()
                ((lit + BASE_LIGHT) / (all + BASE_LIGHT)).coerceIn(0f, 1f)
            }
        } finally {
            pool.shutdownNow()
        }
    }

    /** Evenly spread directions, from straight up to a little below the horizon. */
    private fun direction(i: Int): FloatArray {
        val z = 1f - (i + 0.5f) / DIRECTIONS * (1f - LOWEST)
        val r = sqrt(1f - z * z)
        val turn = i * PI * (3.0 - sqrt(5.0))
        return floatArrayOf(r * cos(turn).toFloat(), r * sin(turn).toFloat(), z)
    }
}
