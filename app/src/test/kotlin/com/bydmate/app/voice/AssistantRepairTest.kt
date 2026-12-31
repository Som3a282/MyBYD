package com.bydmate.app.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The tries that failed in the car on 2026-12-31, and the talk that must stay without effect. */
class AssistantRepairTest {
    private fun words(language: VoiceLanguage) = NluParser.vocabulary(language)

    private fun label(text: String, language: VoiceLanguage): String? =
        (NluParser.parse(text, language) as? ParseResult.Command)?.commands?.let { VoiceCommandLabels.of(it) }

    private fun mend(text: String, language: VoiceLanguage) =
        Misheard.correct(text, language, words(language)) { label(it, language) }

    @Test fun `mirrors misheard in English`() {
        for (said in listOf("Full the merror", "Fooled the merrors.", "Fold the mirrors")) {
            val meant = label(said, VoiceLanguage.EN) ?: mend(said, VoiceLanguage.EN)?.let { label(it, VoiceLanguage.EN) }
            assertEquals(said, label("fold the mirrors", VoiceLanguage.EN), meant)
        }
    }

    @Test fun `mirrors misheard in Arabic`() {
        val open = label("افتح المرايات", VoiceLanguage.AR)
        assertNotNull(open)
        assertEquals(open, mend("افتح مراد", VoiceLanguage.AR)?.let { label(it, VoiceLanguage.AR) })
        assertEquals(open, label("افتحي المرايات", VoiceLanguage.AR))
    }

    @Test fun `the vocabulary is there for both languages`() {
        assertTrue(words(VoiceLanguage.EN).size > 100 && "mirrors" in words(VoiceLanguage.EN))
        assertTrue(words(VoiceLanguage.AR).size > 100)
    }

    @Test fun `talk in the cabin is not turned into a command`() {
        val english = listOf(
            "I told my brother to call me later", "The window seat was already taken", "What did you eat today",
            "He is late again", "Let's go to the beach tomorrow", "The food was cold", "She closed the deal",
            "That was a good movie", "Did you lock the house", "Turn left after the bridge", "I like this song",
        )
        assertEquals(emptyList<String>(), english.filter { label(it, VoiceLanguage.EN) == null && mend(it, VoiceLanguage.EN) != null })
        val arabic = listOf(
            "انت رايح فين النهارده", "ماما كلمتني امبارح", "الجو حر قوي", "عايز اكل حاجة", "مراد جاي بكرة",
            "فتحت الموضوع مع ابوك", "الشباك الواحد خلص", "هنروح البحر بكرة", "قفلت معاه التليفون",
        )
        assertEquals(emptyList<String>(), arabic.filter { label(it, VoiceLanguage.AR) == null && mend(it, VoiceLanguage.AR) != null })
    }

    @Test fun `a long list of cabin talk stays talk`() {
        val lines = requireNotNull(javaClass.getResource("/voice/cabin_talk.txt")).readText().lines().filter(String::isNotBlank)
        assertTrue(lines.size > 100)
        val taken = lines.mapNotNull { line ->
            val language = if (line.any { it in 'ء'..'ي' }) VoiceLanguage.AR else VoiceLanguage.EN
            val plain = label(line, language)
            val put = if (plain == null) mend(line, language) ?: RouteRequest.of(line, language)?.let { "route: $it" } else null
            put?.takeIf { !MeaningText.forbids(MeaningText.normalize(line)) }?.let { "$line -> $it" }
        }
        assertEquals(emptyList<String>(), taken)
    }

    @Test fun `routes by name`() {
        assertEquals("City Stars", RouteRequest.of("Navigate to city stores.", VoiceLanguage.EN)?.let(PlaceNames::known))
        assertNotNull(RouteRequest.of("Navigate to Cairo Festival", VoiceLanguage.EN))
        assertNotNull(RouteRequest.of("وديني سيتي ستارز", VoiceLanguage.AR))
        assertEquals(RouteRequest.HOME, RouteRequest.of("take me home", VoiceLanguage.EN))
        assertNull(RouteRequest.of("we went to the city stores yesterday", VoiceLanguage.EN))
        assertNull(RouteRequest.of("open my window", VoiceLanguage.EN))
    }

    @Test fun `a second try is for the assistant, other talk is not`() {
        val again = SecondTry()
        assertFalse(again.isOne("open them", 0L) { true })
        again.missed(listOf("full the merror"), 1_000L)
        assertTrue(again.isOne("fool the mirror", 5_000L) { false })
        assertTrue(again.isOne("open the mirrors", 5_000L) { true })
        assertFalse(again.isOne("he called me yesterday", 5_000L) { false })
        assertFalse(again.isOne("fool the mirror", 60_000L) { true })
        repeat(3) { again.missed(listOf("full the merror"), 1_000L) }
        assertFalse(again.isOne("full the merror", 2_000L) { true })
    }

    @Test fun `what is understood is shown as a sentence`() {
        assertEquals("Did you say: open the trunk?", CommandSentence.didYouSay("Open the trunk", VoiceLanguage.EN))
        assertTrue(CommandSentence.mustAsk(listOf("trunk_open")))
        assertFalse(CommandSentence.mustAsk(listOf("mirrors_fold")))
        assertTrue(CommandSentence.routeShown("City Stars", "Waze", saved = false, online = true, VoiceLanguage.EN).contains("choose it in Waze"))
    }

    @Test fun `each personality has its own words in both languages`() {
        for (language in listOf(VoiceLanguage.EN, VoiceLanguage.AR)) {
            for (persona in listOf(AgentPersona.SNARKY, AgentPersona.ENGINEER)) {
                for (key in listOf("Готово", "Выполняю", "Не получилось", "Ошибка", "Не понял")) {
                    assertTrue(PersonaPhrases.say(key, persona, language) in language.outcomePhrases(persona))
                }
                assertNull(PersonaPhrases.say("free text", persona, language))
            }
            assertNull(PersonaPhrases.say("Готово", AgentPersona.NAVIGATOR, language))
        }
    }
}
