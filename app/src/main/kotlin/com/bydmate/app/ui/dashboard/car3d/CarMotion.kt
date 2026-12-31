package com.bydmate.app.ui.dashboard.car3d

import com.bydmate.app.data.car.CarShape
import com.bydmate.app.data.car.model3d.CarGroup
import com.bydmate.app.data.car.model3d.CarPose
import kotlin.math.abs
import kotlin.math.exp

/** Where the car and the camera are now and where they are going. Not tied to the screen or its clock. */
internal class CarMotion {

    var pose = CarPose.CLOSED
        private set
    var turn = CarCamera.FROM_FRONT
        private set
    private var targetPose = CarPose.CLOSED
    private var targetTurn = CarCamera.FROM_FRONT
    private var byHand = 0f
    private var held = false
    private var started = false

    /** True while another frame is needed. */
    val moving: Boolean
        get() = abs(targetTurn + byHand - turn) > STILL_TURN || CarGroup.entries.any { abs(targetPose[it] - pose[it]) > STILL }

    /** True when the camera was turned by hand and let go: after a while it should go [home]. */
    val away: Boolean get() = byHand != 0f && !held

    fun show(shape: CarShape) {
        val behind = shape.layers().first() == "rear"
        val from = if (behind) CarCamera.FROM_BEHIND else CarCamera.FROM_FRONT
        targetPose = CarPose.of(shape)
        // Turned by hand it stays there until it is let go.
        if (byHand != 0f) byHand += targetTurn - from
        targetTurn = from
        if (!started) {
            // The first picture is the car as it stands, not one that is just opening up.
            pose = targetPose
            turn = targetTurn
            started = true
        }
    }

    fun grab() {
        held = true
    }

    fun drag(degrees: Float) {
        byHand += degrees
        turn = targetTurn + byHand
    }

    fun release() {
        held = false
    }

    fun home() {
        if (held) return
        // The short way round.
        while (turn - targetTurn > HALF_TURN) turn -= 2 * HALF_TURN
        while (turn - targetTurn < -HALF_TURN) turn += 2 * HALF_TURN
        byHand = 0f
    }

    fun step(seconds: Float) {
        val share = 1f - exp(-seconds * SPEED)
        pose = pose.towards(targetPose, share)
        turn += (targetTurn + byHand - turn) * (1f - exp(-seconds * TURN_SPEED))
        if (!moving) {
            pose = targetPose
            turn = targetTurn + byHand
        }
    }

    private companion object {
        const val SPEED = 7f
        const val TURN_SPEED = 5f
        const val STILL = 0.003f
        const val STILL_TURN = 0.05f
        const val HALF_TURN = 180f
    }
}
