package com.bydmate.app.voice

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SpokenPhrasesTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun `a full stop or a question mark ends a sentence, a number does not`() {
        assertEquals(listOf("I'm great, thank you.", "How can I help?"), SpokenPhrases.sentences("I'm great, thank you. How can I help?"))
        assertEquals(listOf("أنا بخير.", "أساعدك في إيه؟"), SpokenPhrases.sentences("أنا بخير. أساعدك في إيه؟"))
        assertEquals(listOf("It is 21.5 degrees."), SpokenPhrases.sentences("It is 21.5 degrees."))
    }

    @Test fun `every pause between sentences has the same length`() {
        fun part(before: Int, after: Int) = FloatArray(before) + FloatArray(100) { 0.5f } + FloatArray(after)
        val out = SpokenPhrases.join(listOf(part(0, 10), part(300, 200), part(80, 0)), 1000)
        val gaps = out.map { if (it == 0f) '0' else '1' }.joinToString("").trim('0').split(Regex("1+")).filter { it.isNotEmpty() }
        assertEquals(2, gaps.size)
        gaps.forEach { assertTrue("${it.length}", it.length in 380..430) }
    }

    @Test fun `a phrase comes back from flash as it was`() {
        val store = PhraseStore(folder.newFolder())
        assertNull(store.read("a"))
        store.write("a", floatArrayOf(0f, 0.5f, -1f))
        assertArrayEquals(floatArrayOf(0f, 0.5f, -1f), store.read("a"), 0.001f)
        assertNull(store.read("b"))
    }

    @Test fun `fixed phrases hold the questions and small talk of a language`() {
        val en = SpokenPhrases.fixed(VoiceLanguage.EN)
        assertTrue("$en", "You're welcome." in en && "How can I help?" in en && Meaning.question("trunk_open", VoiceLanguage.EN) in en)
        assertTrue(SpokenPhrases.fixed(VoiceLanguage.AR).all { text -> text.any { it in 'ء'..'ي' } })
    }

    @Test fun `the closing notes start and end silent and never clip`() {
        val notes = VoiceEarcon.render(listOf(VoiceEarcon.Note(784.0, 0), VoiceEarcon.Note(392.0, 100)), 1.0)
        assertEquals(0, notes.first().toInt())
        assertTrue(kotlin.math.abs(notes.last().toInt()) < 50)
        assertTrue(notes.maxOf { kotlin.math.abs(it.toInt()) } in 3000..30000)
    }
}
