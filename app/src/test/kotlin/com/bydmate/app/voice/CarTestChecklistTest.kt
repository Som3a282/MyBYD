package com.bydmate.app.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Every phrase docs/CAR_TEST_CHECKLIST.md asks the driver to say is one the offline tables run. */
class CarTestChecklistTest {

    private val rows = File("../docs/CAR_TEST_CHECKLIST.md").readLines()
        .filter { Regex("""^\| \d+ \|""").containsMatchIn(it) }
        .map { line -> line.split('|').map { it.substringBefore('(').trim() } }

    @Test fun both_languages_run_the_same_known_command() {
        assertTrue("only ${rows.size} rows", rows.size >= 20)
        rows.forEach { cells ->
            val ar = NluParser.parse(cells[2], VoiceLanguage.AR)
            assertTrue("not recognized: ${cells[2]}", ar != ParseResult.Unrecognized)
            if (cells[3] != "-") assertEquals("row ${cells[1]}", NluParser.parse(cells[3], VoiceLanguage.EN), ar)
        }
    }
}
