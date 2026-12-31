package com.bydmate.app.data.car

import com.bydmate.app.data.remote.DiParsData

/** How far down a window is drawn: the car reports a percentage, the picture knows three steps. */
enum class Pane { UP, HALF, DOWN }

/** One side of the car as the picture shows it. */
data class CarSide(
    val frontDoor: Boolean = false,
    val rearDoor: Boolean = false,
    val frontWindow: Pane = Pane.UP,
    val rearWindow: Pane = Pane.UP,
) {
    val doorOpen: Boolean get() = frontDoor || rearDoor
}

/** What stands open on the car. Anything the car does not report is drawn closed. */
data class CarShape(
    val left: CarSide = CarSide(),
    val right: CarSide = CarSide(),
    val trunk: Boolean = false,
) {
    /** From behind only when the trunk alone is open; the doors are seen from the front. */
    private val fromBehind: Boolean get() = trunk && !left.doorOpen && !right.doorOpen

    /** Names of the pictures that make up this car, the whole car first and then what changes on it. */
    fun layers(): List<String> {
        if (fromBehind) {
            return listOfNotNull("rear", part("b", left.frontWindow.ordinal, left.rearWindow.ordinal))
        }
        return listOfNotNull(
            if (trunk) "trunk" else "front",
            // The far windows are small and behind glass, so they are only drawn up or down.
            part("r", right.frontDoor.step, right.rearDoor.step, right.frontWindow.farStep, right.rearWindow.farStep),
            part("l", left.frontDoor.step, left.rearDoor.step, left.frontWindow.ordinal, left.rearWindow.ordinal),
        )
    }

    private fun part(side: String, vararg steps: Int): String? =
        steps.takeIf { it.any { step -> step > 0 } }?.joinToString("", prefix = side)

    private val Boolean.step: Int get() = if (this) 1 else 0
    private val Pane.farStep: Int get() = (this != Pane.UP).step

    companion object {
        private const val TRUNK_CLOSED = 2
        private const val MOSTLY_DOWN = 75

        fun of(data: DiParsData): CarShape = CarShape(
            left = side(data.doorFL, data.doorRL, data.windowFL, data.windowRL),
            right = side(data.doorFR, data.doorRR, data.windowFR, data.windowRR),
            // A trunk on its way is not closed.
            trunk = data.trunk != null && data.trunk != TRUNK_CLOSED,
        )

        private fun side(frontDoor: Int?, rearDoor: Int?, frontWindow: Int?, rearWindow: Int?) =
            CarSide(isOpen(frontDoor), isOpen(rearDoor), pane(frontWindow), pane(rearWindow))

        private fun isOpen(door: Int?): Boolean = door != null && door > 0

        private fun pane(percent: Int?): Pane = when {
            percent == null || percent <= 0 -> Pane.UP
            percent < MOSTLY_DOWN -> Pane.HALF
            else -> Pane.DOWN
        }
    }
}
