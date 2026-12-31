package com.bydmate.app.voice

import android.content.Context
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.inject.Inject
import javax.inject.Singleton

/** Speech ready to be played somewhere else. */
class SpokenPcm(val samples: FloatArray, val sampleRate: Int)

/**
 * The driver's own words for the locked car, made into sound while the app is up: the helper that
 * plays them outside after the power-off has no voice of its own.
 */
@Singleton
class LockPhrase @Inject constructor(
    @ApplicationContext context: Context,
    private val tts: dagger.Lazy<TtsEngine>,
) {
    private val prefs = context.getSharedPreferences("voice", Context.MODE_PRIVATE)
    @Volatile private var made: Pair<String, ByteArray>? = null

    /** The words and the voice now chosen: another value needs another sound. */
    fun key(): String = "${words()}|${prefs.getString(KEY_VOICE, null)}"

    private fun words(): String =
        text(prefs.getString(KEY_TEXT, null), VoiceLanguage.fromCode(prefs.getString(VoiceLanguage.PREF_KEY, null)))

    /** 16-bit mono at [RATE], or null while no voice can say it. */
    suspend fun pcm(): ByteArray? {
        val text = words()
        val key = key()
        made?.takeIf { it.first == key }?.let { return it.second }
        val spoken = tts.get().render(text)
        Log.i(TAG, "lock phrase: made=${spoken != null}")
        return spoken?.let(::toHelper)?.also { made = key to it }
    }

    companion object {
        private const val TAG = "LockPhrase"
        const val KEY_TEXT = "lock_phrase_text"
        private const val KEY_VOICE = "tts_voice"
        const val RATE = 24_000
        const val MAX_LETTERS = 80
        private const val MAX_SECONDS = 6
        private const val PEAK = 0.9f

        fun text(custom: String?, language: VoiceLanguage): String =
            custom?.trim()?.take(MAX_LETTERS)?.takeIf { it.isNotEmpty() } ?: when (language) {
                VoiceLanguage.AR -> "تم قفل السيارة"
                VoiceLanguage.RU -> "Машина закрыта"
                VoiceLanguage.ES -> "El coche está cerrado"
                else -> "Your car is locked"
            }

        /** To the helper's rate and as loud as it goes: it is heard in the street. */
        internal fun toHelper(spoken: SpokenPcm): ByteArray {
            val step = spoken.sampleRate.toDouble() / RATE
            val count = minOf((spoken.samples.size / step).toInt(), RATE * MAX_SECONDS)
            val loudest = spoken.samples.maxOfOrNull { kotlin.math.abs(it) }?.takeIf { it > 0f } ?: 1f
            val out = ByteBuffer.allocate(count * Short.SIZE_BYTES).order(ByteOrder.LITTLE_ENDIAN)
            for (i in 0 until count) {
                val at = i * step
                val left = spoken.samples[at.toInt()]
                val right = spoken.samples.getOrElse(at.toInt() + 1) { left }
                val value = left + (right - left) * (at - at.toInt()).toFloat()
                out.putShort((value / loudest * PEAK * Short.MAX_VALUE).toInt().toShort())
            }
            return out.array()
        }
    }
}
