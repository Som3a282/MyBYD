package com.bydmate.app.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class ThatOneTest {
    private fun labels(text: String, language: VoiceLanguage): List<String> =
        (NluParser.parse(text, language) as? ParseResult.Command)?.commands.orEmpty().map { VoiceCommandLabels.of(it) }

    private fun check(text: String, language: VoiceLanguage, target: ThatOne.Target, action: String) {
        val said = ThatOne.rewrite(text, language, target)
        assertNotNull("$text not rewritten", said)
        val labels = labels(said!!, language)
        assertEquals("$text -> $said -> $labels", target, ThatOne.Target.of(labels))
        // Mirrors fold and the air conditioner goes off: the same wish under another name.
        val names = when (target) {
            ThatOne.Target.MIRRORS -> mapOf("close" to "_fold", "open" to "_unfold")
            ThatOne.Target.AC -> mapOf("close" to "_off", "open" to "_on")
            else -> emptyMap()
        }
        assertEquals("$text -> $said -> $labels", true, labels.all { (names[action] ?: action) in it })
    }

    @Test fun `every target closes and opens in both languages`() {
        for (t in ThatOne.Target.entries) {
            check("close it", VoiceLanguage.EN, t, "close")
            check("Open it, please.", VoiceLanguage.EN, t, "open")
            check("اقفله", VoiceLanguage.AR, t, "close")
            check("افتحها", VoiceLanguage.AR, t, "open")
            check("اقفليه", VoiceLanguage.AR, t, "close")
            check("يقفلوا.", VoiceLanguage.AR, t, "close")
            check("افتحيها", VoiceLanguage.AR, t, "open")
        }
    }

    @Test fun `the verb alone means the last thing, never the trunk`() {
        for (t in ThatOne.Target.entries - ThatOne.Target.TRUNK) {
            check("Close.", VoiceLanguage.EN, t, "close")
            check("اقفلي.", VoiceLanguage.AR, t, "close")
        }
        assertNull(ThatOne.rewrite("Open.", VoiceLanguage.EN, ThatOne.Target.TRUNK))
        assertNull(ThatOne.rewrite("افتح", VoiceLanguage.AR, ThatOne.Target.TRUNK))
    }

    @Test fun `halfway stays halfway`() = check("open it halfway", VoiceLanguage.EN, ThatOne.Target.REAR_LEFT, "half")

    @Test fun `phrases without a thing are left alone`() {
        assertNull(ThatOne.rewrite("that is nice", VoiceLanguage.EN, ThatOne.Target.DRIVER))
        assertNull(ThatOne.rewrite("close the sunroof", VoiceLanguage.EN, ThatOne.Target.DRIVER))
        assertNull(ThatOne.rewrite("اقفل الشباك", VoiceLanguage.AR, ThatOne.Target.DRIVER))
        assertNull(ThatOne.rewrite("закрой его", VoiceLanguage.RU, ThatOne.Target.DRIVER))
    }

    @Test fun `each speaker has their own, others mean the latest`() {
        val r = RecentTargets()
        assertEquals(RecentTargets.Found.Nothing, r.find(SpeakerSeat.DRIVER, 0))
        r.remember(SpeakerSeat.REAR_LEFT, ThatOne.Target.REAR_LEFT, 0)
        r.remember(SpeakerSeat.PASSENGER, ThatOne.Target.PASSENGER, 1_000)
        assertEquals(RecentTargets.Found.One(ThatOne.Target.REAR_LEFT), r.find(SpeakerSeat.REAR_LEFT, 2_000))
        assertEquals(RecentTargets.Found.One(ThatOne.Target.PASSENGER), r.find(SpeakerSeat.DRIVER, 2_000))
        assertEquals(RecentTargets.Found.Unclear, r.find(null, 2_000))
        assertEquals(RecentTargets.Found.One(ThatOne.Target.PASSENGER), r.find(null, 180_500))
        assertEquals(RecentTargets.Found.Nothing, r.find(SpeakerSeat.REAR_LEFT, 400_000))
    }

    @Test fun `a command on several things is not an it`() {
        assertNull(ThatOne.Target.of(listOf("window_driver_open", "window_passenger_open")))
        assertNull(ThatOne.Target.of(listOf("volume_up")))
        assertEquals(ThatOne.Target.AC, ThatOne.Target.of(listOf("ac_set_temp=22")))
        assertNull(ThatOne.Target.of(listOf("front_trunk_open")))
    }
}
