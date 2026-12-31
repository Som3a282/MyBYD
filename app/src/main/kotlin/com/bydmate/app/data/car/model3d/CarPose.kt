package com.bydmate.app.data.car.model3d

import com.bydmate.app.data.car.CarShape
import com.bydmate.app.data.car.Pane

/** How far each moving piece is open, from 0 (closed) to 1, in the order of [CarGroup]. */
class CarPose(val open: FloatArray) {

    operator fun get(group: CarGroup): Float = open[group.ordinal]

    /** How far [group] gets the light of open doors: a door by itself, the cabin by the widest one. */
    fun doorLight(group: CarGroup): Float = when (group.carrier) {
        CarGroup.BODY, CarGroup.TRUNK -> (CarGroup.DOOR_FL.ordinal..CarGroup.DOOR_RR.ordinal).maxOf { open[it] }
        else -> this[group.carrier]
    }

    fun towards(target: CarPose, share: Float): CarPose =
        CarPose(FloatArray(open.size) { open[it] + (target.open[it] - open[it]) * share })

    /** Where the points of [group] go in this pose. */
    fun placement(group: CarGroup): Placement {
        val hinged = when (group.carrier) {
            CarGroup.DOOR_FL -> door(LEFT, FRONT, -DOOR_DEGREES * this[CarGroup.DOOR_FL])
            CarGroup.DOOR_RL -> door(LEFT, REAR, -DOOR_DEGREES * this[CarGroup.DOOR_RL])
            CarGroup.DOOR_FR -> door(-LEFT, FRONT, DOOR_DEGREES * this[CarGroup.DOOR_FR])
            CarGroup.DOOR_RR -> door(-LEFT, REAR, DOOR_DEGREES * this[CarGroup.DOOR_RR])
            CarGroup.TRUNK -> Placement.hinge(TRUNK_HINGE, TRUNK_DEGREES * this[CarGroup.TRUNK], ACROSS)
            else -> Placement.NONE
        }
        if (group == group.carrier) return hinged
        val down = PANE_TRAVEL * this[group]
        // The panes lean inwards, so on their way down they also move outwards.
        val out = if (group == CarGroup.PANE_FL || group == CarGroup.PANE_RL) PANE_LEAN else -PANE_LEAN
        return hinged * Placement.move(out * down, 0f, -down)
    }

    private fun door(x: Float, y: Float, degrees: Float) = Placement.hinge(floatArrayOf(x, y, 0f), degrees, UP)

    companion object {
        /** A pane this far down is inside the door and not drawn. */
        const val PANE_GONE = 0.97f
        private const val LEFT = 0.948f
        private const val FRONT = -1.084f
        private const val REAR = 0.002f
        private const val DOOR_DEGREES = 58f
        private const val TRUNK_DEGREES = 68f
        private const val PANE_TRAVEL = 0.42f
        private const val PANE_LEAN = 0.38f
        private const val HALF = 0.5f
        private val TRUNK_HINGE = floatArrayOf(0f, 1.411f, 1.586f)
        private val UP = floatArrayOf(0f, 0f, 1f)
        private val ACROSS = floatArrayOf(1f, 0f, 0f)

        val CLOSED = CarPose(FloatArray(CarGroup.entries.size))

        /** All four doors open, panes up. */
        val DOORS = CarPose(FloatArray(CarGroup.entries.size) { if (it in CarGroup.DOOR_FL.ordinal..CarGroup.DOOR_RR.ordinal) 1f else 0f })
        val TRUNK = CarPose(FloatArray(CarGroup.entries.size) { if (it == CarGroup.TRUNK.ordinal) 1f else 0f })

        fun of(shape: CarShape): CarPose {
            val left = shape.left
            val right = shape.right
            return CarPose(
                floatArrayOf(
                    0f, left.frontDoor.step, left.rearDoor.step, right.frontDoor.step, right.rearDoor.step, shape.trunk.step,
                    left.frontWindow.step, left.rearWindow.step, right.frontWindow.step, right.rearWindow.step,
                ),
            )
        }

        private val Boolean.step: Float get() = if (this) 1f else 0f
        private val Pane.step: Float get() = ordinal * HALF
    }
}
