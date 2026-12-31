package com.bydmate.app.voice

import com.bydmate.app.agent.AgentCommandCatalog
import com.bydmate.app.data.remote.DiParsData
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class MeaningTest {

    private val assets = File("src/main/assets/meaning")
    private val labels = File(assets, "labels.txt").readLines().filter { it.isNotBlank() }

    /** The model was trained on these very numbers: one different word piece and its answers drift. */
    @Test fun `text is cleaned and split exactly as in training`() {
        val pieces = File(assets, "vocab.tsv").useLines { WordPieces.read(it) }
        val rows = checkNotNull(javaClass.getResource("/voice/meaning_tokens_golden.tsv")).readText().trim().lines()
        assertTrue("only ${rows.size}", rows.size > 600)
        rows.forEach { row ->
            val (text, clean, ids) = row.split('\t')
            assertEquals(text, clean, MeaningText.normalize(text))
            assertArrayEquals(text, ids.split(' ').map { it.toLong() }.toLongArray(), pieces.encode("query: $clean"))
        }
    }

    @Test fun `the trained part fits its labels and its answers are chances`() {
        val bytes = File(assets, "head.bin").readBytes()
        val numbers = FloatArray(bytes.size / 4)
        java.nio.ByteBuffer.wrap(bytes).order(java.nio.ByteOrder.LITTLE_ENDIAN).asFloatBuffer().get(numbers)
        val guess = MeaningHead(labels, numbers).read(FloatArray(384) { (it % 7) - 3f })
        assertTrue(guess.label in labels)
        assertTrue("${guess.sure}", guess.sure in 0f..1f)
    }

    @Test fun `every action of the model has a question and a command`() {
        val actions = labels - setOf("chat", "ignore")
        assertEquals(actions.toSet(), Meaning.labels)
        val car = car(ac = 1, temp = 22, fan = 3)
        actions.forEach { label ->
            assertNotNull(label, Meaning.question(label, VoiceLanguage.EN))
            assertNotNull(label, Meaning.question(label, VoiceLanguage.AR))
            assertNotNull(label, MeaningCommands.of(label, SpeakerSeat.DRIVER, car))
        }
    }

    @Test fun `commands follow the seat and the state of the car`() {
        assertEquals(listOf("后右打开100"), MeaningCommands.of("window_open", SpeakerSeat.REAR_RIGHT, null))
        assertNull("no such seat heater", MeaningCommands.of("seat_cool_on", SpeakerSeat.REAR_LEFT, null))
        val on = car(ac = 1, temp = 22, fan = 7)
        assertEquals(listOf("设置温度20"), MeaningCommands.of("cooler", SpeakerSeat.DRIVER, on))
        assertEquals(listOf("设置温度24"), MeaningCommands.of("warmer", SpeakerSeat.DRIVER, on))
        assertEquals(listOf("风量7"), MeaningCommands.of("fan_up", SpeakerSeat.DRIVER, on))
        assertEquals(listOf("设置温度16"), MeaningCommands.of("cooler", SpeakerSeat.DRIVER, car(1, 17, 1)))
        val off = car(ac = 0, temp = 22, fan = 0)
        assertEquals(listOf(AgentCommandCatalog.resolve("ac_on", null)), MeaningCommands.of("cooler", SpeakerSeat.DRIVER, off))
        assertEquals(listOf("主驾座椅加热2档"), MeaningCommands.of("warmer", SpeakerSeat.DRIVER, off))
        assertNull(MeaningCommands.of("fan_up", SpeakerSeat.DRIVER, off))
    }

    @Test fun `acts only when sure`() {
        assertEquals(MeaningPlan.Act("cooler"), plan("الجو نار", "cooler", 0.78f))
        assertEquals(MeaningPlan.Ask("cooler"), plan("الجو نار", "cooler", 0.5f))
        assertEquals(MeaningPlan.Unknown, plan("الجو نار", "cooler", 0.2f))
        assertEquals(MeaningPlan.Unknown, Meaning.plan(emptyList()))
        assertEquals(MeaningPlan.NotForUs, plan("he said he will come", "ignore", 0.9f))
        assertEquals(MeaningPlan.Unknown, plan("something", "ignore", 0.3f))
        assertEquals(MeaningPlan.Chat, plan("who won the world cup", "chat", 0.9f))
    }

    @Test fun `the trunk, the locks and the drive modes are always asked about`() {
        listOf("trunk_open", "trunk_close", "doors_unlock", "doors_lock", "mode_sport").forEach {
            assertEquals(MeaningPlan.Ask(it), plan("anything", it, 0.99f))
        }
    }

    @Test fun `a phrase that forbids moves nothing and a doubtful one is asked about`() {
        listOf(
            "don't open the window", "Do not close it", "leave the window open", "keep the light on", "متفتحش الشباك",
            "ما تفتحش الشباك", "متفتحيش الشباك", "بلاش تفتح الشباك", "سيب الشباك مفتوح", "لا تفتح النافذة", "ماتلمسش التكييف",
        ).forEach { assertEquals(it, MeaningPlan.Unknown, plan(it, "window_open", 0.99f)) }
        listOf("I don't want the AC", "مش عايز تكييف", "no more AC").forEach {
            assertEquals(it, MeaningPlan.Ask("ac_off"), plan(it, "ac_off", 0.99f))
        }
        listOf("تحت الشمس حر", "I'm boiling in here", "شغل التكييف").forEach {
            assertEquals(it, MeaningPlan.Act("cooler"), plan(it, "cooler", 0.99f))
        }
    }

    @Test fun `two recognizers that disagree make a question`() {
        val sure = "الجو نار" to MeaningGuess("cooler", 0.8f)
        assertEquals(MeaningPlan.Ask("cooler"), Meaning.plan(listOf("el go nar" to MeaningGuess("window_open", 0.4f), sure)))
        assertEquals(MeaningPlan.Act("cooler"), Meaning.plan(listOf("el go nar" to MeaningGuess("window_open", 0.1f), sure)))
    }

    @Test fun `yes and no in both languages`() {
        listOf("Yes.", "yeah", "Do it", "أيوه", "ايوا", "آه", "تمام", "Aywa").forEach { assertEquals(it, true, YesNo.read(it)) }
        listOf("No", "no, thanks", "لا", "لأ", "خلاص").forEach { assertEquals(it, false, YesNo.read(it)) }
        listOf("open the window", "yes I told him", "", "لا افتح الشباك").forEach { assertNull(it, YesNo.read(it)) }
    }

    /** Late onnxruntime versions report to Microsoft from the moment the app starts. */
    @Test fun `the model's runtime has no telemetry`() {
        assertNotNull(javaClass.classLoader?.getResource("ai/onnxruntime/OrtSession.class"))
        assertNull(javaClass.classLoader?.getResource("ai/onnxruntime/TelemetryInitializer.class"))
    }

    /** The echo filter drops a phrase that repeats our own words. */
    @Test fun `what people say after the greeting is not taken for its echo`() {
        VoiceLanguage.entries.forEach { language ->
            val filter = SelfEchoFilter().apply { noteSpoken(VoiceController.howCanIHelp(language)); onPlaybackEnd() }
            listOf("can you help me", "help me please", "how are you", "I can see nothing", "ازيك", "ممكن تساعدني", "عامل ايه")
                .forEach { assertFalse("$language: $it", filter.isEcho(it)) }
        }
    }

    private fun plan(text: String, label: String, sure: Float) = Meaning.plan(listOf(text to MeaningGuess(label, sure)))

    private fun car(ac: Int, temp: Int, fan: Int): DiParsData = mockk {
        every { acStatus } returns ac
        every { acTemp } returns temp
        every { fanLevel } returns fan
    }
}
