package com.bydmate.app.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OwnPlaceTest {
    private val en = VoiceLanguage.EN
    private val ar = VoiceLanguage.AR
    private val door = mapOf(
        SpeakerSeat.DRIVER to "主驾", SpeakerSeat.PASSENGER to "副驾",
        SpeakerSeat.REAR_LEFT to "后左", SpeakerSeat.REAR_RIGHT to "后右",
    )

    private fun run(text: String, language: VoiceLanguage, seat: SpeakerSeat) =
        (NluParser.parseFrom(text, language, seat) as? ParseResult.Command)?.commands

    private fun everySeat(text: String, language: VoiceLanguage, command: (String) -> List<String>) =
        door.forEach { (seat, name) -> assertEquals("$text from $seat", command(name), run(text, language, seat)) }

    @Test fun `my window is the speaker's in English`() {
        listOf("open my window", "please open my window", "open the window next to me", "open the window")
            .forEach { p -> everySeat(p, en) { listOf("${it}打开100") } }
        listOf("close my window", "close the window").forEach { p -> everySeat(p, en) { listOf("${it}打开0") } }
        everySeat("open my window halfway", en) { listOf("${it}半开") }
        everySeat("open my window a little", en) { listOf("${it}通风") }
    }

    @Test fun `my window is the speaker's in Arabic`() {
        listOf("افتح شباكي", "افتح الشباك بتاعي", "افتح نافذتي", "افتح الشباك اللي جنبي", "افتح الشباك")
            .forEach { p -> everySeat(p, ar) { listOf("${it}打开100") } }
        listOf("اقفل شباكي", "اقفل الشباك").forEach { p -> everySeat(p, ar) { listOf("${it}打开0") } }
    }

    @Test fun `all windows except mine leaves out the speaker's`() {
        listOf("close all windows except mine" to en, "اقفل كل الشبابيك ما عدا شباكي" to ar).forEach { (p, lang) ->
            door.forEach { (seat, name) ->
                val doors = run(p, lang, seat).orEmpty()
                assertEquals("$p from $seat", 3, doors.size)
                assertFalse(doors.any { it.startsWith(name) })
            }
        }
    }

    /** Someone in the back asking for a named window gets that one, never their own. */
    @Test fun `a named window stays the named one from every seat`() {
        listOf(
            en to listOf("open the driver window", "open the passenger window", "open the rear left window",
                "open the right window", "open all windows", "close the front windows", "open the sunroof", "turn on the ac"),
            ar to listOf("افتح شباك السواق", "افتح شباك الراكب", "افتح الشباك الخلفي اليمين", "افتح الشباك ورا شمال",
                "افتح كل الشبابيك", "افتح فتحة السقف"),
        ).forEach { (lang, phrases) ->
            phrases.forEach { p ->
                val plain = NluParser.parse(p, lang)
                door.keys.forEach { assertEquals("$p from $it", plain, NluParser.parseFrom(p, lang, it)) }
            }
        }
    }

    @Test fun `from the driver's seat nothing changes`() {
        listOf("open the window", "open my window", "heat my seat", "close the window halfway").forEach {
            assertEquals(it, NluParser.parse(it, en), NluParser.parseFrom(it, en, SpeakerSeat.DRIVER))
        }
        listOf("افتح الشباك", "افتح شباكي").forEach {
            assertEquals(it, NluParser.parse(it, ar), NluParser.parseFrom(it, ar, SpeakerSeat.DRIVER))
        }
    }

    @Test fun `my seat is the passenger's from the passenger seat and never the driver's from the back`() {
        assertEquals(listOf("副驾座椅加热1档"), run("heat my seat", en, SpeakerSeat.PASSENGER))
        assertEquals(listOf("副驾座椅加热1档"), run("سخن الكرسي بتاعي", ar, SpeakerSeat.PASSENGER))
        assertNull(run("heat my seat", en, SpeakerSeat.REAR_LEFT))
    }

    @Test fun `the answer to which window names a seat`() {
        listOf("driver", "The driver's window", "front left").forEach { assertEquals(it, SpeakerSeat.DRIVER, OwnPlace.answer(it, en)) }
        assertEquals(SpeakerSeat.REAR_LEFT, OwnPlace.answer("the rear left one", en))
        assertEquals(SpeakerSeat.REAR_RIGHT, OwnPlace.answer("behind the passenger", en))
        assertEquals(SpeakerSeat.PASSENGER, OwnPlace.answer("الراكب", ar))
        assertEquals(SpeakerSeat.REAR_RIGHT, OwnPlace.answer("ورا يمين", ar))
        assertEquals(SpeakerSeat.REAR_LEFT, OwnPlace.answer("الخلفي الشمال", ar))
        listOf("left", "turn on the ac", "what time is it").forEach { assertNull(it, OwnPlace.answer(it, en)) }
        assertTrue(OwnPlace.isMine("mine", en))
        assertTrue(OwnPlace.isMine("بتاعي", ar))
    }

    @Test fun `the agent learns the seat only for the speaker's own place`() {
        assertEquals("tell me a joke", OwnPlace.withSeatNote("tell me a joke", en, SpeakerSeat.REAR_LEFT))
        assertTrue(OwnPlace.withSeatNote("my window is dirty", en, SpeakerSeat.REAR_LEFT).contains("rear left"))
        assertTrue(OwnPlace.withSeatNote("my window is dirty", en, null).contains("unknown"))
    }
}
