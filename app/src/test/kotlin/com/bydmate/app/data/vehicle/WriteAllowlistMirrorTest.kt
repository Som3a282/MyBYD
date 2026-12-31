package com.bydmate.app.data.vehicle

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The mirror number is shared with chassis functions: only 1 (fold), 2 (open) and 0 (release) may go out. */
class WriteAllowlistMirrorTest {
    @Test fun `mirror entries are the three measured values`() {
        val al = WriteAllowlist.loadProduction { "{}" }
        for ((name, value) in listOf("mirrors_fold" to 1, "mirrors_unfold" to 2, "mirrors_release" to 0)) {
            val e = al.find(name) ?: error("missing $name")
            assertEquals(1001, e.dev)
            assertEquals(1324556317, e.writeFid)
            assertEquals(value, e.valueMin)
            assertEquals(value, e.valueMax)
        }
    }

    @Test fun `no other value opens up, whatever the source`() {
        val fixture = """
            {
              "lift_three": { "featureId": 1324556317, "deviceType": 1001, "value": 3 }
            }
        """.trimIndent()
        val al = WriteAllowlist.loadProduction { fixture }
        assertNull(al.find("lift_three"))
        val open = al.allEntries().filter { it.dev == 1001 && it.writeFid == 1324556317 }.map { it.valueMin to it.valueMax }.toSet()
        assertEquals(setOf(0 to 0, 1 to 1, 2 to 2), open)
    }

    @Test fun `no command sends the release on its own`() {
        assertTrue(CommandTranslator.resolve("mirrors_release").isEmpty())
        assertTrue(CommandTranslator.resolve("后视镜").isEmpty())
    }
}
