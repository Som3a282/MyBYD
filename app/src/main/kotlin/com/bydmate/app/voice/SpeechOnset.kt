package com.bydmate.app.voice

import kotlin.math.sqrt

/**
 * Notices the start of somebody speaking after a pause, from loudness alone, so that the first words
 * can be read once by the recognizer. Asks at most once per stretch of sound: music or a long talk
 * costs one reading, not a constant one. Fed with 100 ms reads. Pure.
 *
 * Two listeners: the whole sound, and the sound without its low rumble. On the road the noise under the
 * wheels hides a voice from the first one (measured: noise 290 to 730, voice 860 to 1600).
 */
internal class SpeechOnset {
    private val whole = Stretch(OVER_FLOOR)
    private val bright = Stretch(OVER_RUMBLE)
    private var last = 0.0
    private var sinceDue = LONG_ENOUGH

    /** True when enough was said to read it: a short call ended, or a longer phrase has begun. */
    fun push(pcm: ShortArray): Boolean {
        sinceDue++
        val one = whole.push(rms(pcm))
        val two = bright.push(brightness(pcm))
        // Both hear most calls: one reading is enough.
        if (!one && !two || sinceDue < SAME_CALL) return false
        sinceDue = 0
        return true
    }

    fun reset() {
        whole.reset()
        bright.reset()
    }

    /** How far the loudest read since the last call of this stood over the cabin's own noise. */
    fun peaks(): String = "%.1f/%.1f".format(java.util.Locale.US, whole.takePeak(), bright.takePeak())

    /** One loudness against the cabin's own: a level a fifth of the last seconds stayed under. */
    private class Stretch(private val over: Double) {
        private val recent = ArrayDeque<Double>()
        private var sounding = false
        private var asked = false
        private var length = 0
        private var gap = 0
        private var peak = 0.0

        fun push(level: Double): Boolean {
            recent.addLast(level)
            if (recent.size > FLOOR_READS) recent.removeFirst()
            val floor = recent.sorted()[recent.size / 5].coerceAtLeast(MIN_FLOOR)
            peak = maxOf(peak, level / floor)
            if (level > maxOf(floor * over, MIN_LEVEL)) {
                if (!sounding) begin()
                gap = 0
            } else {
                gap++
            }
            if (!sounding) return false
            length++
            val ended = gap >= END_GAP
            val due = !asked && (length >= LONG_ENOUGH || ended && length - gap >= SHORTEST_CALL)
            if (due) asked = true
            if (ended) sounding = false
            return due
        }

        private fun begin() {
            sounding = true
            asked = false
            length = 0
        }

        fun reset() {
            recent.clear()
            sounding = false
        }

        fun takePeak(): Double = peak.also { peak = 0.0 }
    }

    /** Loudness of the difference between neighbouring samples: weakens the low sounds, keeps the voice. */
    private fun brightness(pcm: ShortArray): Double {
        if (pcm.isEmpty()) return 0.0
        var sum = 0.0
        for (s in pcm) {
            val step = s - last
            last = s.toDouble()
            sum += step * step
        }
        return sqrt(sum / pcm.size)
    }

    private fun rms(pcm: ShortArray): Double {
        if (pcm.isEmpty()) return 0.0
        var sum = 0.0
        for (s in pcm) sum += s.toDouble() * s
        return sqrt(sum / pcm.size)
    }

    private companion object {
        const val FLOOR_READS = 50
        const val MIN_FLOOR = 4.0
        const val OVER_FLOOR = 3.5
        const val OVER_RUMBLE = 2.2
        const val MIN_LEVEL = 25.0
        const val END_GAP = 3
        const val LONG_ENOUGH = 14
        const val SHORTEST_CALL = 3
        const val SAME_CALL = 6
    }
}
