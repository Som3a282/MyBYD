package com.bydmate.app.helper.offreport

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.util.Log
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sin

/**
 * A short chime ([LockSound]) from the car's outside speaker, the way BYD's own assistant speaks to
 * passers-by during valet parking (com.byd.autovoice UETtsManager, heard outside a Sealion 06 on
 * 2026-12-30): the broadcast position goes to "outside", the sound plays on the announcement
 * stream, then the ending flag goes out and the position returns to "inside". Without the position
 * the same sound comes from the cabin.
 */
internal object OutsideChime {
    private const val TAG = "OutsideChime"
    private const val ADAS_DEV = 1038
    /** ADAS_UE_BROADCAST_POSITION_SET: 0 = inside, 2 = outside. */
    private const val POSITION_FID = -1442839934
    private const val POSITION_INSIDE = 0
    private const val POSITION_OUTSIDE = 2
    /** ADAS_UE_BROADCAST_ENDING_FLAG_SET: 1 = the announcement is over. */
    private const val ENDING_FID = -1442839933
    private const val ENDED = 1
    /** Outside voice: 0 = not fitted, 1 = fitted and on, 2 = fitted and off. */
    private const val FITTED_DEV = 1001
    private const val FITTED_FID = 832581678
    private const val NOT_FITTED = 0
    private const val TX_GET_INT = 5
    private const val ROUTE_MS = 300L

    /** BYD's announcement stream and the flag its assistant plays outside speech with. */
    private const val ANNOUNCEMENT_STREAM = 15
    private const val ANNOUNCEMENT_FLAG = 0x4000

    private const val SAMPLE_RATE = 24_000
    /** Silence first: the outside amplifier may need a moment to open. */
    private const val LEAD_MS = 350
    private const val TAIL_MS = 400L
    private const val FADE_SAMPLES = 360.0
    private const val VOLUME = 0.7
    /** A bell note loses two thirds of its loudness in this time. */
    private const val BELL_DECAY_S = 0.18

    /** Test seam: plays the chime and returns when it is over; false when nothing could play. */
    @Volatile internal var player: (ShortArray) -> Boolean = ::playPcm

    /** Blocks until the sound is over, at most some eight seconds. False when the car refused the position or nothing played. */
    fun play(sound: LockSound = LockSound.TWO_TONE, phrase: ByteArray? = null): Boolean {
        if (OffWiper.reader(TX_GET_INT, FITTED_DEV, FITTED_FID) == NOT_FITTED) {
            Log.i(TAG, "chime: no outside speaker on this car")
            return false
        }
        val pcm = samples(sound, phrase)
        val write = OffWiper.writer
        val status = write(ADAS_DEV, POSITION_FID, POSITION_OUTSIDE)
        // Without the position the chime would sound in the cabin, where nobody asked for it.
        if (status == null || status < 0) {
            Log.w(TAG, "chime: position refused status=$status")
            return false
        }
        val played = try {
            OffReport.sleep(ROUTE_MS)
            runCatching { player(pcm) }
                .onFailure { Log.w(TAG, "chime: ${it.javaClass.simpleName}: ${it.message}") }
                .getOrDefault(false)
        } finally {
            // Each on its own: a failed ending must not leave the car's voice outside.
            runCatching { write(ADAS_DEV, ENDING_FID, ENDED) }
            runCatching { write(ADAS_DEV, POSITION_FID, POSITION_INSIDE) }
        }
        Log.i(TAG, "chime: status=$status played=$played")
        return played
    }

    private fun playPcm(pcm: ShortArray): Boolean {
        val attributes = AudioAttributes.Builder()
            .setLegacyStreamType(ANNOUNCEMENT_STREAM)
            .setFlags(ANNOUNCEMENT_FLAG)
            .build()
        val format = AudioFormat.Builder()
            .setSampleRate(SAMPLE_RATE)
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
            .build()
        val track = AudioTrack(attributes, format, pcm.size * 2, AudioTrack.MODE_STATIC, AudioManager.AUDIO_SESSION_ID_GENERATE)
        return try {
            track.write(pcm, 0, pcm.size)
            track.play()
            OffReport.sleep(pcm.size * 1000L / SAMPLE_RATE + TAIL_MS)
            track.playbackHeadPosition > 0
        } finally {
            track.release()
        }
    }

    /** What cannot be had (no such file, no voice yet) is the plain chime, never silence. */
    internal fun samples(sound: LockSound, phrase: ByteArray? = null): ShortArray {
        val ready = when (sound) {
            LockSound.CAR_BRAND -> CarSound.samples()
            LockSound.PHRASE -> phrase?.takeIf { it.isNotEmpty() }?.let {
                val shorts = ByteBuffer.wrap(it).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                ShortArray(shorts.remaining()).also(shorts::get)
            }
            else -> return notes(sound)
        } ?: return notes(LockSound.TWO_TONE)
        return ShortArray(SAMPLE_RATE * LEAD_MS / 1000) + ready
    }

    private fun notes(sound: LockSound): ShortArray {
        val lengths = sound.notes.map { SAMPLE_RATE * it.ms / 1000 }
        val out = ShortArray(SAMPLE_RATE * LEAD_MS / 1000 + lengths.sum())
        var start = SAMPLE_RATE * LEAD_MS / 1000
        sound.notes.forEachIndexed { n, note ->
            for (at in 0 until lengths[n]) {
                val fade = min(1.0, min(at, lengths[n] - at) / FADE_SAMPLES)
                val ring = if (sound.bell) exp(-at / (SAMPLE_RATE * BELL_DECAY_S)) else 1.0
                val wave = sin(2 * PI * note.hz * at / SAMPLE_RATE)
                out[start + at] = (wave * Short.MAX_VALUE * VOLUME * fade * ring).toInt().toShort()
            }
            start += lengths[n]
        }
        return out
    }
}
