package com.bydmate.app.helper.offreport

import java.io.BufferedInputStream
import java.io.DataInputStream
import java.io.File
import kotlin.math.abs
import kotlin.math.min

/**
 * The brand sound this car keeps in its own system files, read where it is: nothing of it ships
 * with the app, and a car without the file does not offer it. Eight channels at 48 kHz, 24 bit.
 */
internal object CarSound {
    @Volatile internal var file = File("/product/media/audio/ui/BrandAmpSoundEffect_BS.wav")
    private const val RATE = 48_000
    private const val SAMPLE_BYTES = 3
    /** The rest of the file is only its fading echo. */
    private const val SECONDS = 5.5
    private const val FADE_SECONDS = 1.5
    private const val PEAK = 0.8 * Short.MAX_VALUE
    private const val FORMAT_BYTES = 16
    private const val EXTENSIBLE = 0xFFFE
    private const val MAX_CHANNELS = 16

    fun exists(): Boolean = runCatching { file.canRead() }.getOrDefault(false)

    /** Mono at half the file's rate, or null when the file is missing or of another kind. */
    fun samples(): ShortArray? = runCatching {
        DataInputStream(BufferedInputStream(file.inputStream(), 1 shl 16)).use(::read)
    }.getOrNull()

    private fun read(input: DataInputStream): ShortArray? {
        input.readFully(ByteArray(12))
        var channels = 0
        while (true) {
            val id = ByteArray(4).also(input::readFully).decodeToString()
            val size = Integer.reverseBytes(input.readInt())
            if (id == "data") return if (channels > 0) mix(input, channels, size) else null
            val body = ByteArray(size + size % 2).also(input::readFully)
            if (id == "fmt ") channels = channelsOf(body)
        }
    }

    private fun channelsOf(fmt: ByteArray): Int {
        fun short(at: Int) = (fmt[at].toInt() and 0xFF) or ((fmt[at + 1].toInt() and 0xFF) shl 8)
        val known = fmt.size >= FORMAT_BYTES && short(0) in setOf(1, EXTENSIBLE) && short(14) == SAMPLE_BYTES * 8
        val rate = if (known) short(4) or (short(6) shl 16) else 0
        return if (rate == RATE) short(2).takeIf { it in 1..MAX_CHANNELS } ?: 0 else 0
    }

    /** All channels and every two frames together: a plain low-pass to half the rate. */
    private fun mix(input: DataInputStream, channels: Int, size: Int): ShortArray {
        val block = ByteArray(2 * channels * SAMPLE_BYTES)
        val count = min(size / block.size, (RATE / 2 * SECONDS).toInt())
        val sums = DoubleArray(count) {
            input.readFully(block)
            var sum = 0.0
            for (at in block.indices step SAMPLE_BYTES) {
                sum += (block[at].toInt() and 0xFF) or ((block[at + 1].toInt() and 0xFF) shl 8) or (block[at + 2].toInt() shl 16)
            }
            sum
        }
        val loudest = sums.maxOfOrNull(::abs)?.takeIf { it > 0 } ?: return ShortArray(count)
        val fade = RATE / 2 * FADE_SECONDS
        return ShortArray(count) { (sums[it] / loudest * PEAK * min(1.0, (count - it) / fade)).toInt().toShort() }
    }
}
