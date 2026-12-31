package com.bydmate.app.voice

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import kotlin.math.abs

/** How a text is spoken: one sentence at a time, with a breath between them. Pure. */
internal object SpokenPhrases {
    private val END = Regex("(?<=[.!?؟…])\\s+")
    private const val BREATH_MS = 380
    private const val EDGE_MS = 25
    private const val QUIET = 0.008f

    fun sentences(text: String): List<String> = text.trim().split(END).filter { it.isNotBlank() }

    /** Joins [parts], each cut to its sound, so every full stop is a pause of the same length. */
    fun join(parts: List<FloatArray>, sampleRate: Int): FloatArray {
        if (parts.size == 1) return parts.single()
        val breath = FloatArray(sampleRate * BREATH_MS / 1000)
        val cut = parts.map { trim(it, sampleRate * EDGE_MS / 1000) }.filter { it.isNotEmpty() }
        val out = FloatArray(cut.sumOf { it.size } + breath.size * (cut.size - 1).coerceAtLeast(0))
        var at = 0
        cut.forEachIndexed { i, part ->
            if (i > 0) at += breath.size
            part.copyInto(out, at)
            at += part.size
        }
        return out
    }

    private fun trim(samples: FloatArray, edge: Int): FloatArray {
        val first = samples.indexOfFirst { abs(it) > QUIET }
        if (first < 0) return FloatArray(0)
        val last = samples.indexOfLast { abs(it) > QUIET }
        return samples.copyOfRange((first - edge).coerceAtLeast(0), (last + edge + 1).coerceAtMost(samples.size))
    }

    /** What the assistant says word for word, over and over. */
    fun fixed(language: VoiceLanguage, persona: AgentPersona = AgentPersona.NAVIGATOR): List<String> =
        (listOf(VoiceController.howCanIHelp(language)) + language.outcomePhrases(persona) +
            SmallTalk.answers(language) + Meaning.phrases(language) + Comfort.phrases(language)).distinct()
}

/** Finished phrases on flash: making one takes seconds, reading it back nothing. */
class PhraseStore(private val dir: File) {

    fun has(key: String): Boolean = file(key).exists()

    fun read(key: String): FloatArray? = runCatching {
        val bytes = file(key).takeIf { it.exists() }?.readBytes() ?: return null
        val shorts = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        FloatArray(shorts.remaining()) { shorts.get() / SCALE }
    }.getOrNull()

    fun write(key: String, samples: FloatArray) {
        runCatching {
            dir.mkdirs()
            val bytes = ByteBuffer.allocate(samples.size * Short.SIZE_BYTES).order(ByteOrder.LITTLE_ENDIAN)
            samples.forEach { bytes.putShort((it.coerceIn(-1f, 1f) * SCALE).toInt().toShort()) }
            val part = File(dir, "part")
            part.writeBytes(bytes.array())
            part.renameTo(file(key))
            // Phrases of voices no longer used go first.
            dir.listFiles()?.sortedByDescending { it.lastModified() }?.drop(MAX_FILES)?.forEach { it.delete() }
        }
    }

    private fun file(key: String): File {
        val hash = MessageDigest.getInstance("SHA-1").digest(key.toByteArray())
        return File(dir, hash.joinToString("") { "%02x".format(it) } + ".pcm")
    }

    private companion object {
        const val SCALE = 32767f
        const val MAX_FILES = 250
    }
}
