package com.bydmate.app.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CommandInsideTest {
    private fun find(text: String, language: VoiceLanguage): String? = CommandInside.find(text, language) { said ->
        NluParser.startsLikeCommand(said, language) &&
            NluOutcome.of(NluParser.parseFrom(said, language, SpeakerSeat.DRIVER)) is NluOutcome.Understood
    }

    @Test fun `the command is found in the middle`() {
        assertEquals("close all the windows", find("It's getting loud in here, close all the windows for me darling", VoiceLanguage.EN)?.lowercase())
        assertEquals("open the sunshade", find("I told you to open the sunshade already", VoiceLanguage.EN)?.lowercase())
        assertEquals("افتح الشباك شوية", find("يا عم الدنيا كاتمة افتح الشباك شوية بالله عليك", VoiceLanguage.AR))
        assertEquals("شغل التكييف", find("بقولك إيه يا معلم شغل التكييف بسرعة", VoiceLanguage.AR))
    }

    @Test fun `talk, a don't and changed meanings are not`() {
        listOf("my wife told him close the windows", "why did you open the sunshade", "I will open the window if it gets hot", "open the window 5 fingers please my friend")
            .forEach { assertNull(it, find(it, VoiceLanguage.EN)) }
        listOf("قالي افتح الشباك وانا رفضت", "ما تفتحش الشباك دلوقتي خالص", "امبارح قلتله اقفل الشبابيك كلها")
            .forEach { assertNull(it, find(it, VoiceLanguage.AR)) }
    }

    @Test fun `no Arabic talk or command reads as an English command`() {
        val words = NluParser.vocabulary(VoiceLanguage.EN)
        val arabic = listOf("voice/cabin_talk.txt", "voice/ar_commands_golden.tsv").flatMap { file ->
            javaClass.classLoader!!.getResourceAsStream(file)!!.bufferedReader().readLines().map { it.substringBefore('\t') }
        }.filter { line -> line.any { it in 'ء'..'ي' } }
        val hits = arabic.mapNotNull { line ->
            Misheard.englishInArabic(line, words) { said -> NluOutcome.of(NluParser.parseFrom(said, VoiceLanguage.EN, null)) as? NluOutcome.Understood }
        }
        assertTrue(hits.toString(), hits.isEmpty())
    }

    @Test fun `talk in the cabin holds almost no command even if it were said to us`() {
        val lines = javaClass.classLoader!!.getResourceAsStream("voice/cabin_talk.txt")!!.bufferedReader().readLines()
            .filter { it.isNotBlank() && !it.startsWith("#") }
        val hits = lines.mapNotNull { line ->
            val language = if (line.any { it in 'ء'..'ي' }) VoiceLanguage.AR else VoiceLanguage.EN
            find(line, language)?.let { "$line -> $it" }
        }
        assertTrue(hits.joinToString("\n"), hits.size <= 1)
    }
}
