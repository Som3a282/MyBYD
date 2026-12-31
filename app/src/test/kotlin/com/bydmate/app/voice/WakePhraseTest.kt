package com.bydmate.app.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WakePhraseTest {
    @Test fun `the name comes off however it was written`() {
        for (name in listOf("BYD", "Hey BYD,", "B Y D,", "Hey, B.Y.D.", "iBID", "Hey bee why dee", "Би вай ди,")) {
            assertEquals(name, "open my window", WakePhrase.after("$name open my window"))
        }
        assertEquals("افتح شباكي", WakePhrase.after("يا بي واي دي افتح شباكي"))
        assertEquals("close it", WakePhrase.after("the car hey BYD close it"))
    }

    @Test fun `the spellings heard in the car are calls`() {
        val heard = listOf(
            "AB ID", "A V ID", "HA BID.", "H V ID.", "e BYD", "Hy BID", "BID.", "BиID.", "iBID", "Hey, Ve ID.", "Hey BAD", "V ID.",
            "هاي بي وادي", "بي وأيديه.", "بي وأيدين", "هاي بي وأي دي",
        )
        for (s in heard) assertEquals(s, "", WakePhrase.after(s))
        assertEquals("open my window", WakePhrase.after("Hey Vi ID open my window"))
        assertEquals("افتحي الشباك", WakePhrase.after("هاي بي وأي دي، افتحي الشباك."))
    }

    @Test fun `calls the car wrote down on the second test day`() {
        assertEquals("how are you doing", WakePhrase.after("Hey bi dear, how are you doing"))
        assertEquals("how are you doing", WakePhrase.after("Hi Bd, how are you doing"))
        for (s in listOf("hey dear how are you", "oh dear", "hi baby")) assertNull(s, WakePhrase.after(s))
    }

    @Test fun `ordinary talk is not a call`() {
        val talk = listOf(
            "a video of the trip", "bad weather today", "I did it", "hey dad", "he had to go", "maybe tomorrow", "how are you doing",
            // Everyday Arabic as the English model writes it down.
            "Аlбайти Баид.", "Badi surely a.", "Baid an A.", "Badi Aruhil Bay.", "He abade Zlana.",
            "bye", "ok bye", "I said bye", "bye bye mum", "good bye", "Done.", "via the bridge", "بابا جاي", "بيت كبير", "the price was a bid too high", "I have a bad feeling",
        )
        for (s in talk) assertNull(s, WakePhrase.after(s))
    }

    @Test fun `a plain command keeps all its words`() {
        for (s in listOf("open my window", "close the driver window", "it is too hot", "اقفل شباكي", "set the temperature to 22")) {
            assertNull(s, WakePhrase.after(s))
        }
    }

    @Test fun `only the name is a call`() {
        assertTrue(WakePhrase.isOnlyCall("Hey BYD."))
        assertTrue(WakePhrase.isOnlyCall("Mm"))
        assertFalse(WakePhrase.isOnlyCall("BYD open my window"))
        assertFalse(WakePhrase.isOnlyCall("play some music now"))
    }

    @Test fun `a don't is never cut off`() {
        assertEquals(listOf("open my window", "my window"), WakePhrase.endings("beauty open my window"))
        assertTrue("open my window" !in WakePhrase.endings("please don't open my window"))
        assertEquals(emptyList<String>(), WakePhrase.endings("بلاش تفتح الشباك دلوقتي"))
        assertEquals(emptyList<String>(), WakePhrase.endings("اوعى تفتح الشباك دلوقتي"))
        assertTrue("open my window" !in WakePhrase.endings("do not open my window"))
    }
}
