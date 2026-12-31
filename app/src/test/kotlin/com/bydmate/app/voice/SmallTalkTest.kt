package com.bydmate.app.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Test

class SmallTalkTest {
    private fun en(text: String) = SmallTalk.reply(text, VoiceLanguage.EN)?.id
    private fun ar(text: String) = SmallTalk.reply(text, VoiceLanguage.AR)?.id

    @Test fun `everyday phrases have an answer`() {
        assertEquals("how_are_you", en("How are you doing?"))
        assertEquals("how_are_you", en("How are you"))
        assertEquals("thanks", en("Thank you."))
        assertEquals("who_are_you", en("What's your name?"))
        assertEquals("how_are_you", ar("إزيك عامل إيه؟"))
        assertEquals("how_are_you", ar("عاملة إيه"))
        assertEquals("thanks", ar("شكراً"))
        assertEquals("salam", ar("السلام عليكم"))
        assertEquals("good_morning", ar("صباح الخير"))
    }

    @Test fun `nothing more ends it, a question does not`() {
        for (s in listOf("Nothing", "Nothing, thank you.", "That's all", "Гудбай", "Okay thank you")) assertTrue(s, SmallTalk.ends(en(s).orEmpty()))
        for (s in listOf("خلاص شكرا", "مفيش حاجة", "شكرا.", "لا شكرا")) assertTrue(s, SmallTalk.ends(ar(s).orEmpty()))
        assertFalse(SmallTalk.ends(en("how are you").orEmpty()))
    }

    @Test fun `no answer holds a thank you the driver may say next`() {
        val all = VoiceLanguage.entries.flatMap(SmallTalk::answers)
        assertEquals(emptyList<String>(), all.filter { "thank" in it.lowercase() || "شكر" in it })
    }

    @Test fun `anything longer or a command has none`() {
        for (s in listOf("how are you going to open it", "thank you mum for the food", "open my window", "")) assertNull(s, en(s))
        for (s in listOf("قلت له شكرا امبارح", "افتحي الشباك", "")) assertNull(s, ar(s))
    }

    @Test fun `wordings take turns`() {
        assertNotEquals(SmallTalk.reply("how are you", VoiceLanguage.EN, 0)?.text, SmallTalk.reply("how are you", VoiceLanguage.EN, 1)?.text)
    }
}
