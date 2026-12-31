package com.bydmate.app.ui.dashboard.car3d

import com.bydmate.app.data.car.CarShape
import com.bydmate.app.data.car.CarSide
import com.bydmate.app.data.car.model3d.CarGroup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CarMotionTest {

    private val doorOpen = CarShape(left = CarSide(frontDoor = true))

    private fun CarMotion.settle(): Int {
        var frames = 0
        while (moving && frames < 1000) {
            step(1 / 60f)
            frames++
        }
        return frames
    }

    @Test
    fun `the first picture is the car as it stands`() {
        val motion = CarMotion().apply { show(doorOpen) }
        assertEquals(1f, motion.pose[CarGroup.DOOR_FL], 0f)
        assertFalse(motion.moving)
    }

    @Test
    fun `a door opens smoothly and then the car rests`() {
        val motion = CarMotion().apply { show(CarShape()) }
        motion.show(doorOpen)
        motion.step(0.1f)
        assertTrue(motion.pose[CarGroup.DOOR_FL] in 0.2f..0.8f)
        assertTrue(motion.settle() in 20..90)
        assertEquals(1f, motion.pose[CarGroup.DOOR_FL], 0f)
    }

    @Test
    fun `the trunk alone is seen from behind`() {
        val motion = CarMotion().apply { show(CarShape()) }
        motion.show(CarShape(trunk = true))
        motion.settle()
        assertEquals(CarCamera.FROM_BEHIND, motion.turn, 0f)
        motion.show(CarShape(left = CarSide(frontDoor = true), trunk = true))
        motion.settle()
        assertEquals(CarCamera.FROM_FRONT, motion.turn, 0f)
    }

    @Test
    fun `a finger turns it at once and it stays until sent home the short way`() {
        val motion = CarMotion().apply { show(CarShape()) }
        motion.grab()
        motion.drag(300f)
        assertEquals(CarCamera.FROM_FRONT + 300f, motion.turn, 1e-3f)
        motion.home()
        assertFalse("still held", motion.away)
        assertEquals(CarCamera.FROM_FRONT + 300f, motion.turn, 1e-3f)
        motion.release()
        assertTrue(motion.away)
        assertFalse(motion.moving)
        motion.home()
        assertEquals(CarCamera.FROM_FRONT - 60f, motion.turn, 1e-3f)
        motion.settle()
        assertEquals(CarCamera.FROM_FRONT, motion.turn, 0f)
        assertFalse(motion.away)
    }

    @Test
    fun `a door that opens does not pull the car out of the hand`() {
        val motion = CarMotion().apply { show(CarShape()) }
        motion.grab()
        motion.drag(40f)
        motion.show(CarShape(trunk = true))
        motion.settle()
        assertEquals(CarCamera.FROM_FRONT + 40f, motion.turn, 0.1f)
        assertEquals(1f, motion.pose[CarGroup.TRUNK], 0f)
    }
}
