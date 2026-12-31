package com.bydmate.app.voice

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sin

/** Short soft notes in place of beeps: up for yes, down for the end. */
class VoiceEarcon(private val volume: Int = 70) {
    fun ok() = play(OK)
    fun start() = ok()
    fun fail() = play(FAIL)

    /** Soft double cue when an utterance is dropped while another turn is still running. */
    fun busy() = play(BUSY)

    /** Session-stop cue: distinct from ok() so switching the agent on and off are
     *  tellable apart by ear. */
    fun off() = play(OFF)

    private fun play(notes: List<Note>) {
        runCatching {
            Thread {
                runCatching {
                    val samples = render(notes, volume / FULL_VOLUME)
                    val track = track(samples.size)
                    track.write(samples, 0, samples.size, AudioTrack.WRITE_BLOCKING)
                    track.play()
                    Thread.sleep(samples.size * MS_PER_SECOND / SAMPLE_RATE + TAIL_MS)
                    track.release()
                }
            }.start()
        }
    }

    // BYD "Voice" stream (17), same route as agent TTS: cues stay audible while a session
    // ducks STREAM_MUSIC to near-zero -- on the music stream every earcon was swallowed by
    // the session's own duck (field report APK 340). Fall back to the music stream if the
    // firmware rejects the custom stream type.
    private fun track(samples: Int): AudioTrack =
        runCatching { newTrack(SherpaTtsEngine.BYD_STREAM_BTTS, samples) }.getOrNull()
            ?: newTrack(AudioManager.STREAM_MUSIC, samples)

    private fun newTrack(stream: Int, samples: Int): AudioTrack {
        val track = AudioTrack(
            AudioAttributes.Builder().setLegacyStreamType(stream).build(),
            AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).setSampleRate(SAMPLE_RATE).build(),
            samples * Short.SIZE_BYTES, AudioTrack.MODE_STATIC, AudioManager.AUDIO_SESSION_ID_GENERATE,
        )
        if (track.state == AudioTrack.STATE_UNINITIALIZED) {
            track.release()
            error("no track on stream $stream")
        }
        return track
    }

    internal class Note(val hz: Double, val atMs: Int, val gain: Double = 1.0)

    companion object {
        internal const val SAMPLE_RATE = 44_100
        private const val MS_PER_SECOND = 1000L
        private const val FULL_VOLUME = 100.0
        private const val TAIL_MS = 80L

        private val OK = listOf(Note(659.3, 0), Note(987.8, 70))
        private val FAIL = listOf(Note(440.0, 0), Note(392.0, 110))
        private val BUSY = listOf(Note(587.3, 0, 0.6), Note(587.3, 120, 0.6))
        private val OFF = listOf(Note(783.99, 0, 0.8), Note(587.33, 100, 0.7), Note(392.0, 200, 0.7))

        private const val RING_MS = 420
        private const val ATTACK_MS = 6.0
        private const val DECAY_MS = 95.0
        private const val FADE_MS = 40.0
        private const val PEAK = 0.38
        private const val OVERTONE = 0.22

        /** Rounded bell-like notes: a soft start, a quick natural fade, one quiet overtone. */
        internal fun render(notes: List<Note>, volume: Double): ShortArray {
            val perMs = SAMPLE_RATE / MS_PER_SECOND.toDouble()
            val out = DoubleArray(((notes.maxOf { it.atMs } + RING_MS) * perMs).toInt())
            for (note in notes) {
                val from = (note.atMs * perMs).toInt()
                for (i in 0 until (RING_MS * perMs).toInt()) {
                    if (from + i >= out.size) break
                    val ms = i / perMs
                    val shape = min(1.0, ms / ATTACK_MS) * exp(-ms / DECAY_MS) * min(1.0, (RING_MS - ms) / FADE_MS)
                    val angle = 2 * PI * note.hz * i / SAMPLE_RATE
                    out[from + i] += note.gain * shape * (sin(angle) + OVERTONE * sin(2 * angle) * exp(-ms / DECAY_MS))
                }
            }
            return ShortArray(out.size) { (out[it] * PEAK * volume * Short.MAX_VALUE).toInt().coerceIn(-32768, 32767).toShort() }
        }
    }
}
