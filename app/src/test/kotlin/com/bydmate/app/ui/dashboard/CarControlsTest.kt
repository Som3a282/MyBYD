package com.bydmate.app.ui.dashboard

import com.bydmate.app.data.remote.DiParsData
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CarControlsTest {

    private val car = CarStatus(connected = true, locked = true, openDoors = 0, openWindows = 0, trunk = Hatch.CLOSED, mirrorsFolded = false, climateOn = false)

    @Test
    fun `values are read the way the car reports them`() {
        val status = carStatus(testCar(lock = 2, trunk = 2, windows = listOf(0, 40, null, 100), ac = 1), connected = true)
        assertEquals(true, status.locked)
        assertEquals(Hatch.CLOSED, status.trunk)
        assertEquals(2, status.openWindows)
        assertEquals(true, status.climateOn)
        assertEquals(false, carStatus(testCar(lock = 1), true).locked)
        assertEquals(Hatch.OPEN, carStatus(testCar(trunk = 1), true).trunk)
        assertEquals(Hatch.MOVING, carStatus(testCar(trunk = 3), true).trunk)
    }

    @Test
    fun `an unknown value stays unknown`() {
        val status = carStatus(testCar(lock = 0), connected = true)
        assertNull(status.locked)
        assertNull(status.trunk)
        assertNull(status.openWindows)
        assertNull(status.climateOn)
    }

    @Test
    fun `old readings are not shown once the car stops answering`() {
        assertEquals(CarStatus(), carStatus(testCar(lock = 2, trunk = 2), connected = false))
        assertEquals(CarStatus(), carStatus(null, connected = true))
        CarControl.entries.forEach { assertTrue(actionsFor(it, CarStatus()).isEmpty()) }
    }

    @Test
    fun `a button does the opposite of what the car reports`() {
        assertEquals(listOf(CarAction.UNLOCK), actionsFor(CarControl.LOCKS, car))
        assertEquals(listOf(CarAction.LOCK), actionsFor(CarControl.LOCKS, car.copy(locked = false)))
        assertEquals(listOf(CarAction.TRUNK_OPEN), actionsFor(CarControl.TRUNK, car))
        assertEquals(listOf(CarAction.TRUNK_CLOSE), actionsFor(CarControl.TRUNK, car.copy(trunk = Hatch.OPEN)))
        assertEquals(listOf(CarAction.CLIMATE_ON), actionsFor(CarControl.CLIMATE, car))
        assertEquals(listOf(CarAction.CLIMATE_OFF), actionsFor(CarControl.CLIMATE, car.copy(climateOn = true)))
    }

    @Test
    fun `mirrors and the set temperature are read and offered`() {
        assertEquals(true, carStatus(testCar(mirrors = 1), true).mirrorsFolded)
        assertEquals(false, carStatus(testCar(mirrors = 2), true).mirrorsFolded)
        assertNull(carStatus(testCar(mirrors = 0), true).mirrorsFolded)
        assertEquals(22, carStatus(testCar(temp = 22), true).acTemp)
        assertNull(carStatus(testCar(temp = 0), true).acTemp)
        assertEquals(listOf(CarAction.MIRRORS_FOLD), actionsFor(CarControl.MIRRORS, car))
        assertEquals(listOf(CarAction.MIRRORS_UNFOLD), actionsFor(CarControl.MIRRORS, car.copy(mirrorsFolded = true)))
        assertTrue(actionsFor(CarControl.MIRRORS, car.copy(mirrorsFolded = null)).isEmpty())
    }

    @Test
    fun `nothing is offered for a state that is unknown or moving`() {
        assertTrue(actionsFor(CarControl.LOCKS, car.copy(locked = null)).isEmpty())
        assertTrue(actionsFor(CarControl.TRUNK, car.copy(trunk = Hatch.MOVING)).isEmpty())
        assertTrue(actionsFor(CarControl.TRUNK, car.copy(trunk = null)).isEmpty())
        assertTrue(actionsFor(CarControl.CLIMATE, car.copy(climateOn = null)).isEmpty())
    }

    @Test
    fun `the roof can be stopped and only opening the car asks first`() {
        assertTrue(CarAction.ROOF_STOP in actionsFor(CarControl.ROOF, car))
        assertEquals(setOf(CarAction.UNLOCK, CarAction.TRUNK_OPEN), CarAction.entries.filter { it.confirm != null }.toSet())
        assertNotNull(CarAction.UNLOCK.confirm)
    }

    @Suppress("LongParameterList")
    private fun testCar(
        lock: Int? = null, trunk: Int? = null, windows: List<Int?> = List(4) { null }, ac: Int? = null,
        mirrors: Int? = null, temp: Int? = null,
    ): DiParsData =
        mockk {
            every { lockFL } returns lock
            every { this@mockk.trunk } returns trunk
            every { acStatus } returns ac
            every { mirrorFold } returns mirrors
            every { acTemp } returns temp
            every { doorFL } returns 0
            every { doorFR } returns 0
            every { doorRL } returns 0
            every { doorRR } returns 0
            every { windowFL } returns windows[0]
            every { windowFR } returns windows[1]
            every { windowRL } returns windows[2]
            every { windowRR } returns windows[3]
        }
}
