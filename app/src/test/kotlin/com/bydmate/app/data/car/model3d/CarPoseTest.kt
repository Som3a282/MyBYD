package com.bydmate.app.data.car.model3d

import com.bydmate.app.data.car.CarShape
import com.bydmate.app.data.car.CarSide
import com.bydmate.app.data.car.Pane
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CarPoseTest {

    private fun moved(pose: CarPose, group: CarGroup, vararg point: Float) =
        FloatArray(3).also { pose.placement(group).point(point, 0, it, 0) }

    @Test
    fun `a closed car moves nothing`() {
        CarGroup.entries.forEach { assertArrayEquals(floatArrayOf(0.9f, -0.2f, 1f), moved(CarPose.CLOSED, it, 0.9f, -0.2f, 1f), 1e-5f) }
    }

    @Test
    fun `each door swings outwards on its own side`() {
        val open = CarPose.of(CarShape(left = CarSide(true, true), right = CarSide(true, true)))
        assertTrue(moved(open, CarGroup.DOOR_FL, 0.95f, -0.1f, 0.8f)[0] > 1.5f)
        assertTrue(moved(open, CarGroup.DOOR_RL, 0.95f, 0.9f, 0.8f)[0] > 1.5f)
        assertTrue(moved(open, CarGroup.DOOR_FR, -0.95f, -0.1f, 0.8f)[0] < -1.5f)
        assertTrue(moved(open, CarGroup.DOOR_RR, -0.95f, 0.9f, 0.8f)[0] < -1.5f)
    }

    @Test
    fun `the trunk goes up and the panes go down with their door`() {
        val open = CarPose.of(CarShape(left = CarSide(frontDoor = true, frontWindow = Pane.HALF), trunk = true))
        assertTrue(moved(open, CarGroup.TRUNK, 0f, 2f, 1f)[2] > 1.8f)
        assertEquals(0.5f, open[CarGroup.PANE_FL], 0f)
        val pane = moved(open, CarGroup.PANE_FL, 0.8f, -0.3f, 1.3f)
        assertEquals(1.3f - 0.21f, pane[2], 1e-4f)
        assertTrue(pane[0] > 1f)
        assertEquals(0f, open[CarGroup.PANE_RR], 0f)
    }

    @Test
    fun `a closed door keeps its light while another one is open`() {
        val open = CarPose.of(CarShape(right = CarSide(frontDoor = true)))
        assertEquals(0f, open.doorLight(CarGroup.DOOR_FL), 0f)
        assertEquals(1f, open.doorLight(CarGroup.DOOR_FR), 0f)
        assertEquals(1f, open.doorLight(CarGroup.BODY), 0f)
    }
}
