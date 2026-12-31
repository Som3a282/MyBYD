package com.bydmate.app.voice

import kotlin.math.log10
import kotlin.math.sqrt

/**
 * Where a phrase was spoken. [channel] is the zero-based microphone of that seat in the car's
 * six-channel capture, measured on a left-hand-drive Sealion 06 EV (DiLink 5.0); channels 2 and 3
 * carry no speech. Left and right are the car's own, whatever the reading direction of the UI.
 */
enum class SpeakerSeat(val channel: Int, val isLeft: Boolean, val isFront: Boolean) {
    DRIVER(channel = 0, isLeft = true, isFront = true),
    PASSENGER(channel = 1, isLeft = false, isFront = true),
    REAR_LEFT(channel = 4, isLeft = true, isFront = false),
    REAR_RIGHT(channel = 5, isLeft = false, isFront = false),
}

/** Loudness (RMS) of one captured frame at every seat microphone, in [SpeakerSeat] order. */
internal class SeatLevels(private val rms: FloatArray) {
    val loudest: SpeakerSeat = SpeakerSeat.entries[rms.indices.maxBy { rms[it] }]
    val peak: Float = rms[loudest.ordinal]

    /** How much louder the loudest seat is than the next one, dB. */
    val marginDb: Float = run {
        val second = rms.filterIndexed { i, _ -> i != loudest.ordinal }.max()
        DB_PER_DECADE * log10(maxOf(peak, 1f) / maxOf(second, 1f))
    }

    override fun toString(): String = rms.joinToString("/") { it.toInt().toString() }

    private companion object {
        const val DB_PER_DECADE = 20f
    }
}

/**
 * Splits interleaved six-channel PCM into the one channel the recognizer hears and the per-seat
 * loudness. The recognizer stays on a microphone until another seat has clearly led for
 * [SWITCH_FRAMES] frames in a row, so a door slam or a cough never flips it mid-word.
 */
internal class SeatMicSplitter {
    private var active = SpeakerSeat.DRIVER
    private var challenger: SpeakerSeat? = null
    private var challengerFrames = 0

    /** [samples] counts samples, not frames; an incomplete last frame is dropped. */
    fun split(interleaved: ShortArray, samples: Int): Pair<ShortArray, SeatLevels> {
        val frames = samples / CHANNELS
        val levels = SeatLevels(FloatArray(SpeakerSeat.entries.size) { rms(interleaved, frames, SpeakerSeat.entries[it].channel) })
        follow(levels)
        return ShortArray(frames) { interleaved[it * CHANNELS + active.channel] } to levels
    }

    private fun follow(levels: SeatLevels) {
        val lead = levels.loudest.takeIf { it != active && levels.peak >= MIN_LEVEL && levels.marginDb >= CLEAR_MARGIN_DB }
        challengerFrames = if (lead != null && lead == challenger) challengerFrames + 1 else if (lead != null) 1 else 0
        challenger = lead
        if (lead != null && challengerFrames >= SWITCH_FRAMES) {
            active = lead
            challenger = null
            challengerFrames = 0
        }
    }

    private fun rms(pcm: ShortArray, frames: Int, channel: Int): Float {
        if (frames == 0) return 0f
        var sum = 0.0
        for (i in 0 until frames) {
            val s = pcm[i * CHANNELS + channel].toDouble()
            sum += s * s
        }
        return sqrt(sum / frames).toFloat()
    }

    companion object {
        const val CHANNELS = 6
        const val CHANNEL_INDEX_MASK = 0x3F
        const val CLEAR_MARGIN_DB = 3f
        /** The quiet cabin measured 5..15 on every microphone, speech 80 and up. */
        const val MIN_LEVEL = 30f
        private const val SWITCH_FRAMES = 2
    }
}

/**
 * Decides which seat a phrase came from. Fed with the levels of the frames the recognizer got, in
 * order and on the same coroutine as its events. Only loud frames with a clear leader vote, so
 * noise that reaches every microphone alike decides nothing; no clear winner means null, and the
 * caller asks instead of guessing.
 */
internal class SeatTracker {
    private val frames = ArrayDeque<SeatLevels>()
    private var speaking = false

    fun onFrame(levels: SeatLevels?) {
        if (levels == null) return
        frames.addLast(levels)
        val keep = if (speaking) MAX_FRAMES else PRE_ROLL_FRAMES
        while (frames.size > keep) frames.removeFirst()
    }

    /** The detector reports speech a little late: the frames just before it belong to the phrase. */
    fun onSpeechStart() {
        while (frames.size > PRE_ROLL_FRAMES) frames.removeFirst()
        speaking = true
    }

    /** The seat so far, for the overlay to follow while the phrase is still being spoken. */
    fun current(): SpeakerSeat? = if (speaking) decide().seat else null

    /** Ends the phrase: its seat, and a log line with loudness numbers only. */
    fun onUtterance(): Verdict = decide().also {
        frames.clear()
        speaking = false
    }

    private fun decide(): Verdict {
        if (frames.isEmpty()) return Verdict(null, "no seat microphones")
        // The peak of the clear frames only: a door slam reaches every microphone alike and would
        // otherwise push the speech around it under the floor.
        val clear = frames.filter { it.peak >= SeatMicSplitter.MIN_LEVEL && it.marginDb >= SeatMicSplitter.CLEAR_MARGIN_DB }
        val floor = (clear.maxOfOrNull { it.peak } ?: 0f) * QUIET_SHARE
        val votes = clear.filter { it.peak >= floor }
        val counts = votes.groupingBy { it.loudest }.eachCount()
        val best = counts.maxByOrNull { it.value }
        val seat = best?.takeIf { it.value >= MIN_VOTES && it.value >= votes.size * MIN_SHARE }?.key
        val margin = votes.map { it.marginDb }.average().takeUnless { it.isNaN() } ?: 0.0
        val loud = frames.maxByOrNull { it.peak }
        return Verdict(seat, "seat=${seat ?: "unsure"} votes=$counts of ${frames.size} margin=${margin.toInt()}dB loudest=$loud")
    }

    data class Verdict(val seat: SpeakerSeat?, val log: String)

    private companion object {
        const val PRE_ROLL_FRAMES = 5
        const val MAX_FRAMES = 150
        const val MIN_VOTES = 3
        const val MIN_SHARE = 0.75f
        /** Frames more than ~12 dB under the phrase's peak are pauses and room echo. */
        const val QUIET_SHARE = 0.25f
    }
}
