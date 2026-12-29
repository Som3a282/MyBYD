package com.bydmate.app.voice

import com.bydmate.app.data.vehicle.CommandTranslator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The Arabic command table: the golden corpus, its safety, and the normalization it relies on. */
class VoiceDictionaryArTest {

    private val dictionary = VoiceDictionary.load(VoiceLangPack.AR)

    private fun rows(): List<RuGoldenCorpus.Row> {
        val stream = requireNotNull(javaClass.classLoader?.getResourceAsStream("voice/ar_commands_golden.tsv"))
        return RuGoldenCorpus.parse(stream.bufferedReader(Charsets.UTF_8).readText())
    }

    private fun actual(row: RuGoldenCorpus.Row) =
        RuGoldenCorpus.render(NluParser.parse(row.utterance, VoiceLanguage.AR))

    @Test fun golden_corpus_matches_exactly() {
        val misses = rows().filter { actual(it) != it.expected }
            .joinToString("\n") { "\"${it.utterance}\" ${VoiceLangPack.AR.words(it.utterance)} => ${actual(it)} (want ${it.expected})" }
        assertTrue("corpus has only ${rows().size} rows", rows().size >= 130)
        assertTrue(misses, misses.isEmpty())
    }

    @Test fun danger_rows_never_open_more_than_asked() {
        val failures = rows().filter { it.danger && RuGoldenCorpus.doesMoreThanExpected(it.expected, actual(it)) }
        assertTrue(failures.joinToString("\n") { it.utterance }, failures.isEmpty())
    }

    @Test fun no_two_templates_disagree() {
        assertEquals(emptyList<String>(), dictionary.conflicts())
    }

    /** Seat levels are written outside [CommandTranslator]; the English table is the reference for those. */
    @Test fun every_command_is_one_the_car_or_the_english_table_knows() {
        fun commands(d: VoiceDictionary) = d.phrases().map { it.second }
            .filterIsInstance<ParseResult.Command>().flatMap { it.commands }.toSet()
        val known = commands(VoiceDictionary.load(VoiceLangPack.EN))
        val unknown = commands(dictionary).filter { it !in known && CommandTranslator.resolve(it).isEmpty() }
        assertEquals(emptyList<String>(), unknown)
    }

    @Test fun phrases_that_open_never_start_with_a_closing_verb() {
        val closing = setOf("اقفل", "قفل", "اغلق", "اغلاق", "سكر", "ارفع", "طلع")
        val bad = dictionary.phrases().filter { (phrase, result) ->
            phrase.substringBefore(' ') in closing && result is ParseResult.Command &&
                result.commands.any { it.endsWith("打开100") || it.endsWith("全开") }
        }.take(5).toList()
        assertTrue(bad.toString(), bad.isEmpty())
    }

    @Test fun normalization_folds_spelling_articles_and_numbers() {
        val ar = VoiceLangPack.AR
        assertEquals(listOf("افتح", "شباك"), ar.words("اِفتح الشبّاك"))
        assertEquals(ar.words("تدفئة"), ar.words("تدفئه"))
        assertEquals(listOf("25"), ar.words("خمسة وعشرين"))
        assertEquals(listOf("15"), ar.words("خمسة عشر"))
        assertEquals(listOf("11"), ar.words("حداشر"))
        assertEquals(listOf("22", "درجه"), ar.words("٢٢°"))
        assertEquals(listOf("50", "بالميه"), ar.words("خمسين في المية"))
        assertEquals(listOf("ل", "24"), ar.words("ل24"))
        assertEquals(
            listOf(listOf("افتح", "شباك"), listOf("شغل", "تكييف")),
            ar.split(ar.words("افتح الشباك وشغل التكييف")),
        )
    }

    @Test fun questions_are_answered_in_arabic() {
        assertEquals("المدى 310 كيلومتر.", VehicleQuestion.RANGE.answer(null, 310.0, VoiceLanguage.AR))
        VehicleQuestion.entries.forEach { q ->
            val said = q.answer(null, 310.0, VoiceLanguage.AR)
            assertFalse("$q speaks Russian", said.orEmpty().any { it in 'а'..'я' || it in 'А'..'Я' })
        }
        assertNotNull(VoiceLangPack.of(VoiceLanguage.AR))
    }
}
