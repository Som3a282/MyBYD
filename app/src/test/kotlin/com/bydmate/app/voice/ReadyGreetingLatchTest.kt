package com.bydmate.app.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReadyGreetingLatchTest {
    private val t0 = 1_800_000_000_000L
    private fun ReadyGreetingLatch.at(sec: Int, power: Int?, speed: Int? = 0, gear: Int = 1, brake: Int = 0) =
        onSample(t0 + sec * 1000L, StartReading(power, speed, gear, brake))

    @Test fun `opening the door is silent, the brake start speaks once`() {
        val latch = ReadyGreetingLatch(t0)
        latch.onCarStart()
        (0..70 step 5).forEach { assertFalse("$it", latch.at(it, 2)) }
        assertFalse(latch.at(71, 2, brake = 2))
        assertFalse(latch.at(72, 0, brake = 2))
        assertTrue(latch.at(74, 2, brake = 2))
        assertFalse(latch.at(75, 2))
        assertFalse(latch.at(80, 2, gear = 4))
    }

    @Test fun `a missed drop is made up for by the gear`() {
        val latch = ReadyGreetingLatch(t0 - 3_600_000)
        assertFalse(latch.at(0, 2))
        assertFalse(latch.at(5, 2, brake = 30))
        assertTrue(latch.at(10, 2, gear = 4))
        assertFalse(latch.at(11, 2, gear = 4))
    }

    @Test fun `a drop without the brake is not a start`() {
        val latch = ReadyGreetingLatch(t0 - 3_600_000)
        latch.at(0, 2)
        latch.at(5, 0)
        assertFalse(latch.at(6, 2))
    }

    @Test fun `started straight from off with the brake pressed`() {
        val latch = ReadyGreetingLatch(t0 - 3_600_000)
        assertFalse(latch.at(0, 0, brake = 3))
        assertTrue(latch.at(1, 2, brake = 3))
    }

    @Test fun `the drop from pressing start again on the way is not a new start`() {
        val latch = ReadyGreetingLatch(t0)
        assertFalse(latch.at(5, 2))
        assertFalse(latch.at(6, 0, brake = 3))
        assertFalse(latch.at(7, 2, brake = 3))
    }

    @Test fun `greets again after off and on in the same process`() {
        val latch = ReadyGreetingLatch(t0)
        latch.at(5, 2)
        latch.at(10, 0)
        latch.at(25, 0, brake = 3)
        assertTrue(latch.at(30, 2, brake = 3))
    }

    @Test fun `one slow off reading is enough, and so is a sleep`() {
        val latch = ReadyGreetingLatch(t0)
        latch.at(5, 2)
        latch.at(10, 0)
        assertFalse(latch.at(40, 2))
        assertTrue(latch.at(41, 2, gear = 4))
        assertFalse(latch.at(7200, 2))
        assertTrue(latch.at(7205, 2, gear = 2))
    }

    @Test fun `stays silent when the app restarts during a start or on the road`() {
        assertFalse(ReadyGreetingLatch(t0).at(20, 2, gear = 4))
        val moving = ReadyGreetingLatch(t0 - 600_000)
        assertFalse(moving.at(0, 2, speed = 60, gear = 4))
        assertFalse(moving.at(5, 2, gear = 4))
    }

    @Test fun `door opened first, then started and already rolling at the first ready reading`() {
        val latch = ReadyGreetingLatch(t0 - 3_600_000)
        assertFalse(latch.at(0, 0))
        assertFalse(latch.at(30, 1))
        assertTrue(latch.at(60, 2, speed = 12, gear = 4))
        assertFalse(latch.at(61, 2, speed = 15, gear = 4))
    }

    @Test fun `welcomes once without car data, then still says ready once when it arrives`() {
        val latch = ReadyGreetingLatch(0L)
        assertTrue(latch.welcomeDue(t0))
        assertFalse(latch.welcomeDue(t0 + 30_000))
        assertTrue(latch.at(120, 2, gear = 4))
        assertFalse(latch.at(125, 2, gear = 4))
    }

    @Test fun `welcomes again when the car data stayed away after a sleep`() {
        val latch = ReadyGreetingLatch(0L)
        latch.at(0, 2)
        assertFalse(latch.welcomeDue(t0 + 30_000))
        assertTrue(latch.welcomeDue(t0 + 3_600_000))
    }

    @Test fun `it goes on waiting until the car is started`() {
        val latch = ReadyGreetingLatch(t0 - 3_600_000)
        latch.at(0, 2)
        assertTrue(latch.waiting)
        latch.at(5, 2, gear = 4)
        assertFalse(latch.waiting)
    }

    @Test fun `no welcome once the car has spoken`() {
        val latch = ReadyGreetingLatch(0L)
        latch.at(0, 1)
        assertFalse(latch.welcomeDue(t0 + 30_000))
    }

    @Test fun `the owner's phrase wins, blank means the voice's own`() {
        assertEquals("Let us go", ReadyGreetingText.ready(VoiceLanguage.EN, " Let us go "))
        assertEquals("Your car is ready to drive", ReadyGreetingText.ready(VoiceLanguage.EN, " "))
        assertEquals("السيارة جاهزة للقيادة", ReadyGreetingText.ready(VoiceLanguage.AR, null))
    }

    @Test fun `already rolling at the first reading after a boot is a start`() {
        val latch = ReadyGreetingLatch(t0 - 3_600_000)
        latch.onCarStart(t0)
        assertTrue(latch.at(20, 2, speed = 12, gear = 4))
        assertFalse(latch.at(21, 2, speed = 15, gear = 4))
    }

    @Test fun `a start only the helper saw greets once, whatever comes after`() {
        val latch = ReadyGreetingLatch(t0)
        latch.onCarStart(t0)
        assertEquals(null, latch.onHelperStart(0, 0, 40_000))
        assertEquals(true, latch.onHelperStart(30_000, 0, 41_000))
        // The second boot event of the same start.
        latch.onCarStart(t0 + 3_000)
        assertEquals(false, latch.onHelperStart(30_000, 41_000, 43_000))
        assertFalse(latch.at(5, 2, gear = 4))
    }

    @Test fun `a greeting from before a reboot and an old start do not count`() {
        val latch = ReadyGreetingLatch(t0)
        latch.onCarStart(t0)
        assertEquals(null, latch.onHelperStart(30_000, 0, 200_000))
        assertEquals(true, latch.onHelperStart(30_000, 90_000_000, 41_000))
    }
}
