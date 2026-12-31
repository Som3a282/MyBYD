package com.bydmate.app.helper.offreport

import com.bydmate.app.helper.push.FID_PUSH_OK
import com.bydmate.app.helper.push.FidPushSink
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The outside chime: once per arm, only after the power-off and only once the doors are locked. */
@RunWith(RobolectricTestRunner::class)
class OffLockChimeTest {
    private val level = 315621418
    private var sink: FidPushSink? = null
    private val tasks = ArrayDeque<Runnable>()
    private val events = mutableListOf<String>()
    private var lock: Int? = 1
    private var refuse = false
    private var power = 2
    private var now = 1_000L
    private var fitted = 1

    private val realRegistrar = OffReport.registrar
    private val realSchedule = OffReport.schedule
    private val realReader = OffReport.reader
    private val realSleep = OffReport.sleep
    private val realClock = OffReport.monoClock
    private val realPlayer = OutsideChime.player

    @Before fun setUp() {
        OffReport.resetForTest()
        OffWiper.resetForTest()
        OffLockChime.resetForTest()
        OffReport.registrar = { _, _, s -> sink = s; FID_PUSH_OK }
        OffReport.schedule = { delayMs, task -> tasks += Runnable { now += delayMs; task.run() } }
        OffReport.monoClock = { now }
        OffReport.reader = { _, _ -> power }
        OffReport.sleep = {}
        OffWiper.reader = { _, _, fid -> if (fid == 832581678) fitted else lock }
        OffWiper.writer = { dev, fid, value -> events += "$dev/$fid=$value"; if (refuse) -10011 else 1 }
        OutsideChime.player = { events += "sound"; true }
    }

    @After fun tearDown() {
        OffReport.registrar = realRegistrar
        OffReport.schedule = realSchedule
        OffReport.reader = realReader
        OffReport.sleep = realSleep
        OffReport.monoClock = realClock
        OutsideChime.player = realPlayer
        OffReport.resetForTest()
        OffWiper.resetForTest()
        OffLockChime.resetForTest()
    }

    private fun runTasks(limit: Int = Int.MAX_VALUE): Int {
        var ran = 0
        while (tasks.isNotEmpty() && ran < limit) { tasks.removeFirst().run(); ran++ }
        return ran
    }

    private fun arm() {
        OffLockChime.arm(1032, 1081081864)
        runTasks()
    }

    private fun powerOff() {
        sink!!.onEvent(level, 2, 0.0, 1L)
        sink!!.onEvent(level, 0, 0.0, 2L)
        power = 0
    }

    private val outside = listOf("1038/-1442839934=2", "sound", "1038/-1442839933=1", "1038/-1442839934=0")

    @Test fun `plays outside once the doors are locked and puts the position back`() {
        arm()
        powerOff()
        runTasks(limit = 3)
        assertTrue(events.isEmpty())
        lock = 2
        runTasks()
        assertEquals(outside, events)
        powerOff()
        runTasks()
        assertEquals("one arm, one chime", outside, events)
    }

    @Test fun `a car left unlocked stays silent and stops being asked`() {
        arm()
        powerOff()
        assertEquals((OffLockChime.WAIT_MS / OffLockChime.CHECK_MS).toInt() + 1, runTasks())
        assertTrue(events.isEmpty())
    }

    @Test fun `a lock found hours later, after the unit slept, is silent`() {
        arm()
        powerOff()
        runTasks(limit = 2)
        now += 3 * 3_600_000L
        lock = 2
        runTasks()
        assertTrue(events.isEmpty())
    }

    @Test fun `disarmed or back on before the lock is silent`() {
        arm()
        OffLockChime.disarm()
        lock = 2
        powerOff()
        runTasks()
        OffLockChime.arm(1032, 1081081864)
        runTasks()
        powerOff()
        power = 2
        runTasks()
        assertTrue(events.isEmpty())
    }

    @Test fun `an arm from the app's last second does not silence it`() {
        arm()
        powerOff()
        lock = 2
        OffLockChime.arm(1032, 1081081864)
        runTasks()
        assertEquals(outside, events)
    }

    @Test fun `a car without the outside speaker gets no writes`() {
        fitted = 0
        assertFalse(OutsideChime.play())
        assertTrue(events.isEmpty())
    }

    @Test fun `no sound when the car refuses the outside position, and it returns inside after a crash`() {
        refuse = true
        assertFalse(OutsideChime.play())
        assertFalse("sound" in events)
        refuse = false
        events.clear()
        OutsideChime.player = { error("boom") }
        assertFalse(OutsideChime.play())
        assertEquals("1038/-1442839934=0", events.last())
    }
}
