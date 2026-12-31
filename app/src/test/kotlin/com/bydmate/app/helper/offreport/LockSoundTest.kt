package com.bydmate.app.helper.offreport

import com.bydmate.app.voice.LockPhrase
import com.bydmate.app.voice.SpokenPcm
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs

class LockSoundTest {
    private val realFile = CarSound.file

    @After fun restore() { CarSound.file = realFile }

    private fun wav(channels: Int, frames: Int): File = File.createTempFile("brand", ".wav").apply {
        deleteOnExit()
        val data = frames * channels * 3
        val b = ByteBuffer.allocate(44 + data).order(ByteOrder.LITTLE_ENDIAN)
        b.put("RIFF".toByteArray()).putInt(36 + data).put("WAVE".toByteArray())
        b.put("fmt ".toByteArray()).putInt(16).putShort(1).putShort(channels.toShort()).putInt(48_000)
            .putInt(48_000 * channels * 3).putShort((channels * 3).toShort()).putShort(24)
        b.put("data".toByteArray()).putInt(data)
        repeat(frames * channels) { b.put(0).put(0).put(if (it / channels / 48 % 2 == 0) 20 else -20) }
        writeBytes(b.array())
    }

    @Test fun `every made sound differs, is heard and never clips`() {
        val made = LockSound.entries.filter { it.notes.isNotEmpty() }.map { OutsideChime.samples(it) }
        assertEquals(5, made.map { it.toList() }.distinct().size)
        made.forEach { pcm -> assertTrue(pcm.maxOf { abs(it.toInt()) } in 10_000..32_000) }
        assertEquals(LockSound.TWO_TONE, LockSound.of(99))
        assertEquals(LockSound.entries.size, LockSound.entries.map { it.code }.distinct().size)
    }

    @Test fun `the car's own sound is read from its file, half the rate, five and a half seconds at most`() {
        CarSound.file = wav(8, 48_000 * 7)
        val pcm = CarSound.samples()!!
        assertEquals((24_000 * 5.5).toInt(), pcm.size)
        assertTrue(pcm.maxOf { abs(it.toInt()) } in 25_000..27_000)
        assertTrue(abs(pcm.last().toInt()) < 100)
    }

    @Test fun `without the file or the voice the plain chime sounds`() {
        CarSound.file = File("/nowhere.wav")
        assertNull(CarSound.samples())
        val plain = OutsideChime.samples(LockSound.TWO_TONE)
        assertArrayEquals(plain, OutsideChime.samples(LockSound.CAR_BRAND))
        assertArrayEquals(plain, OutsideChime.samples(LockSound.PHRASE, null))
    }

    @Test fun `a phrase reaches the helper at its rate, loud and not too long`() {
        val second = FloatArray(44_100) { if (it / 50 % 2 == 0) 0.1f else -0.1f }
        val bytes = LockPhrase.toHelper(SpokenPcm(second, 44_100))
        assertEquals(24_000 * 2, bytes.size)
        val lead = OutsideChime.samples(LockSound.PHRASE, bytes).size - 24_000
        assertEquals(24_000 * 350 / 1000, lead)
        assertTrue(OutsideChime.samples(LockSound.PHRASE, bytes).maxOf { abs(it.toInt()) } > 29_000)
        assertEquals(24_000 * 6 * 2, LockPhrase.toHelper(SpokenPcm(FloatArray(44_100 * 9) { 0.5f }, 44_100)).size)
    }
}
