package com.bydmate.app.ui.dashboard.car3d

import com.bydmate.app.data.car.model3d.CarDraw
import com.bydmate.app.data.car.model3d.CarGroup
import com.bydmate.app.data.car.model3d.CarMesh
import com.bydmate.app.data.car.model3d.CarPose

/** A thinned-out copy of the car's points: enough to know how much room it takes and what is in front. */
internal class CarOutline(mesh: CarMesh) {

    private val samples = FloatArray(mesh.draws.sumOf { samplesOf(it) } * AXES)
    private val groups = mutableListOf<Pair<CarGroup, IntRange>>()
    private val middles: Map<CarDraw, FloatArray>
    private val moved = FloatArray(samples.size)

    init {
        var out = 0
        middles = mesh.draws.associateWith { draw ->
            val from = out
            val middle = FloatArray(AXES)
            val count = samplesOf(draw)
            repeat(count) { i ->
                val point = mesh.faces.getInt((draw.first + i * STEP) * Int.SIZE_BYTES)
                repeat(AXES) { axis ->
                    val value = mesh.points.getFloat(point * CarMesh.STRIDE + axis * Float.SIZE_BYTES)
                    samples[out++] = value
                    middle[axis] += value / count
                }
            }
            groups += draw.group to (from until out)
            middle
        }
    }

    /** The points where they are in [pose]. The same array every time. */
    fun points(pose: CarPose): FloatArray {
        val placements = CarGroup.entries.associateWith(pose::placement)
        groups.forEach { (group, range) ->
            val placement = placements.getValue(group)
            for (at in range step AXES) placement.point(samples, at, moved, at)
        }
        return moved
    }

    /** [draws] with the farthest first, as glass has to be drawn. */
    fun farthestFirst(draws: List<CarDraw>, pose: CarPose, camera: CarCamera): List<CarDraw> = draws.sortedByDescending {
        val at = FloatArray(AXES)
        pose.placement(it.group).point(middles.getValue(it), 0, at, 0)
        camera.distanceTo(at[0], at[1], at[2])
    }

    private companion object {
        const val AXES = 3
        const val STEP = 151

        fun samplesOf(draw: CarDraw): Int = (draw.count + STEP - 1) / STEP
    }
}
