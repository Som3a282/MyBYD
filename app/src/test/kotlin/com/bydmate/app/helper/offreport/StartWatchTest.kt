package com.bydmate.app.helper.offreport

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class StartWatchTest {
    private val realSchedule = OffReport.schedule
    private val realReader = OffReport.reader
    private val realClock = OffReport.monoClock
    private val tasks = ArrayDeque<Runnable>()
    private var now = 10_000L
    private var state: Int? = 2
    private var brake: Int? = 0

    @Before fun setUp() {
        StartWatch.resetForTest()
        OffReport.schedule = { delay, task -> tasks += Runnable { now += delay; task.run() } }
        OffReport.monoClock = { now }
        OffReport.reader = { dev, _ -> if (dev == 1013) brake else state }
    }

    @After fun tearDown() {
        OffReport.schedule = realSchedule
        OffReport.reader = realReader
        OffReport.monoClock = realClock
        StartWatch.resetForTest()
    }

    private fun steps(n: Int) = repeat(n) { tasks.removeFirstOrNull()?.run() }

    @Test fun `a quick brake start is seen while no app runs`() {
        StartWatch.onPowerOn()
        steps(3)
        brake = 40; state = 0
        steps(3)
        state = 2
        steps(1)
        assertEquals(now, StartWatch.startedAtMs)
        assertTrue(tasks.isEmpty())
    }

    @Test fun `an opened door is no start, and the watch ends`() {
        StartWatch.onPowerOn()
        steps(4)
        state = 0
        steps(2)
        state = 2
        steps(5_000)
        assertEquals(0L, StartWatch.startedAtMs)
        assertTrue(tasks.isEmpty())
    }

    @Test fun `switching off forgets the start`() {
        brake = 40; state = 0
        StartWatch.onPowerOn()
        steps(2)
        state = 2
        steps(2)
        assertTrue(StartWatch.startedAtMs > 0)
        StartWatch.onPowerOff()
        assertEquals(0L, StartWatch.startedAtMs)
    }
}
