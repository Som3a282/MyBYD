package com.bydmate.app.voice

import org.junit.Assert.assertEquals
import org.junit.Test

class SpeechOnsetTest {
    private fun SpeechOnset.feed(reads: Int, level: Int): Int =
        (1..reads).count { push(ShortArray(1600) { i -> (if (i % 2 == 0) level else -level).toShort() }) }

    @Test fun `a short call is read once, when it ends`() {
        val onset = SpeechOnset()
        assertEquals(0, onset.feed(30, 10))
        assertEquals(0, onset.feed(7, 900))
        assertEquals(1, onset.feed(10, 10))
    }

    @Test fun `a long talk is read once, at its start`() {
        val onset = SpeechOnset()
        onset.feed(30, 10)
        assertEquals(1, onset.feed(40, 900))
    }

    @Test fun `each call after a pause is read`() {
        val onset = SpeechOnset()
        onset.feed(30, 10)
        assertEquals(3, (1..3).sumOf { onset.feed(7, 900) + onset.feed(9, 10) })
    }

    @Test fun `steady music and clicks cost nothing`() {
        val onset = SpeechOnset()
        onset.feed(50, 400)
        assertEquals(0, onset.feed(200, 420))
        val quiet = SpeechOnset()
        quiet.feed(30, 10)
        assertEquals(0, quiet.feed(1, 900) + quiet.feed(10, 10))
    }

    /** Rumble of the road at [road] and a voice at [voice], both as measured in the car while driving. */
    private fun SpeechOnset.drive(reads: Int, road: Int, voice: Int, random: java.util.Random): Int {
        var low = 0.0
        return (1..reads).count { read ->
            push(ShortArray(1600) { i ->
                low = low * 0.98 + random.nextGaussian() * road * 0.2
                (low + voice * 1.41 * kotlin.math.sin(2 * Math.PI * 700 * (read * 1600 + i) / 16_000)).toInt().toShort()
            })
        }
    }

    @Test fun `a call over road noise is read, the road alone is not`() {
        val random = java.util.Random(1)
        val onset = SpeechOnset()
        assertEquals(0, onset.drive(600, 450, 0, random))
        assertEquals(5, (1..5).sumOf { onset.drive(8, 450, 900, random) + onset.drive(20, 450, 0, random) })
    }
}
