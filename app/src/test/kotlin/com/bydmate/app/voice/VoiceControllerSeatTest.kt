package com.bydmate.app.voice

import android.content.Context
import com.bydmate.app.agent.AgentOrchestrator
import com.bydmate.app.agent.AgentResult
import com.bydmate.app.agent.AgentTools
import com.bydmate.app.data.automation.ActionDispatcher
import com.bydmate.app.data.automation.DispatchResult
import com.bydmate.app.data.local.entity.ActionDef
import com.bydmate.app.util.appStringsOver
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.util.Collections

/** From the seat microphones to the window: capture levels, speaker, command, overlay side. */
class VoiceControllerSeatTest {

    /** One phrase: its text and how loud each seat's microphone heard it. */
    private class Phrase(val text: String, vararg val rms: Int) {
        /** What the other language's model makes of it. */
        var other: String? = null
    }

    /** Emits the phrase's events at the frames the real detector would. */
    private class ScriptedAsr(private val texts: Channel<Phrase>) : ContinuousAsr {
        override fun isReady() = true
        override fun transcribe(pcm: Flow<ShortArray>): Flow<ContinuousAsrEvent> = flow {
            var n = 0
            pcm.collect {
                n++
                if (n % FRAMES == 3) emit(ContinuousAsrEvent.SpeechStart)
                if (n % FRAMES == 0) texts.receive().let { p -> emit(ContinuousAsrEvent.Utterance(p.text, p.other?.let { { it } })) }
            }
        }
    }

    private val frames = Channel<SeatLevels?>(Channel.UNLIMITED)
    private val texts = Channel<Phrase>(Channel.UNLIMITED)
    private val sent: MutableList<String> = Collections.synchronizedList(mutableListOf())
    private val asked: MutableList<String> = Collections.synchronizedList(mutableListOf())
    private val moved: MutableList<SpeakerSeat> = Collections.synchronizedList(mutableListOf())
    private val routes: MutableList<String> = Collections.synchronizedList(mutableListOf())
    private val shown: MutableList<String> = Collections.synchronizedList(mutableListOf())
    private val journal = VoiceJournal()
    private var controller: VoiceController? = null

    @After fun tearDown() {
        controller?.takeIf { it.sessionActive() }?.onPttPressed()
        frames.close()
    }

    private fun start(
        seatAware: Boolean = true,
        language: VoiceLanguage = VoiceLanguage.EN,
        wokenFrom: SpeakerSeat? = null,
    ): VoiceController {
        val capture = mockk<AudioCapture>(relaxed = true)
        every { capture.captureSession(any(), any<(ShortArray) -> Any?>()) } answers {
            val mark = secondArg<(ShortArray) -> Any?>()
            frames.receiveAsFlow().map { MicFrame(ShortArray(160), mark(ShortArray(160)), it) }
        }
        val dispatcher = mockk<ActionDispatcher>(relaxed = true)
        coEvery { dispatcher.dispatch(any<ActionDef>(), any()) } answers {
            sent += firstArg<ActionDef>().command
            DispatchResult(true)
        }
        val agent = mockk<AgentOrchestrator>(relaxed = true)
        coEvery { agent.expectsFollowUp() } returns false
        coEvery { agent.ask(any(), any(), any()) } answers {
            asked += firstArg<String>()
            AgentResult.Disabled
        }
        val gate = mockk<VoiceGate>()
        every { gate.isEnabled() } returns true
        every { gate.vehicleSnapshot() } returns null
        every { gate.ttsEnabled() } returns false
        every { gate.closeAfterCommand() } returns false
        every { gate.seatAware() } returns seatAware
        every { gate.wakeWord() } returns (wokenFrom != null)
        val resolver = mockk<VoiceAutomationResolver>()
        coEvery { resolver.match(any()) } returns null
        val tts = mockk<TtsEngine>(relaxed = true) { every { speaking } returns MutableStateFlow(false) }
        val context = mockk<Context>(relaxed = true)
        return VoiceController(capture, dispatcher, mockk(relaxed = true), gate, mockk(relaxed = true), resolver, agent,
            context, tts, journal, ScriptedAsr(texts),
            agentIdentity = { AgentIdentity("", AgentPersona.NAVIGATOR, language = language) },
            ttsModelManager = mockk(relaxed = true), ruStressMarker = RuStressMarker { null },
            selectedTtsVoice = { TtsVoiceCatalog.byId("dmitri") }, appStrings = appStringsOver(context),
        ).also {
            it.injectForTest()
            it.showHeardHook = { text -> shown += text }
            it.moveOverlayHook = { seat -> moved += seat }
            controller = it
            if (wokenFrom == null) it.onPttPressed() else assertTrue(it.onWakeWord(wokenFrom))
        }
    }

    private fun VoiceController.injectForTest() {
        val tools = mockk<AgentTools>(relaxed = true)
        coEvery { tools.routeToName(any()) } answers {
            routes += firstArg<String>()
            AgentTools.HomeWorkRoute(null, false, PlaceNames.known(firstArg()), "{}")
        }
        injectAgentTools(tools)
    }

    /** A phrase that must leave no trace: nothing done, asked or journaled. */
    private fun ignored(phrase: Phrase) {
        val before = Triple(journal.entries.value.size, sent.toList(), asked.toList())
        say(phrase)
        Thread.sleep(400)
        // A phrase that comes while the last one is still being worked on is dropped.
        while (controller?.routingJobForTest() != null) Thread.sleep(10)
        Thread.sleep(30)
        assertEquals(before, Triple(journal.entries.value.size, sent.toList(), asked.toList()))
    }

    private fun say(phrase: Phrase) {
        texts.trySend(phrase)
        repeat(FRAMES) {
            frames.trySend(if (phrase.rms.isEmpty()) null else SeatLevels(FloatArray(phrase.rms.size) { phrase.rms[it].toFloat() }))
        }
    }

    private fun VoiceController.hear(phrase: Phrase) {
        val before = journal.entries.value.size
        say(phrase)
        val deadline = System.currentTimeMillis() + 10_000
        while (journal.entries.value.size == before || routingJobForTest() != null) {
            if (System.currentTimeMillis() > deadline) fail("not routed: ${phrase.text}")
            Thread.sleep(10)
        }
        Thread.sleep(30) // the routing job clears its busy flag right after leaving the slot
    }

    private val rearRight = intArrayOf(320, 448, 339, 1198)
    private val passenger = intArrayOf(317, 661, 235, 307)
    private val unclear = intArrayOf(296, 328, 329, 330)

    @Test fun `my window closes the speaker's and the overlay follows`() {
        val c = start()
        c.hear(Phrase("close my window", *rearRight))
        c.hear(Phrase("close my window", *passenger))
        assertEquals(listOf("后右打开0", "副驾打开0"), sent)
        assertEquals(listOf(SpeakerSeat.REAR_RIGHT, SpeakerSeat.PASSENGER), moved)
    }

    @Test fun `Arabic works the same`() {
        start(language = VoiceLanguage.AR).hear(Phrase("اقفل شباكي", *rearRight))
        assertEquals(listOf("后右打开0"), sent)
    }

    @Test fun `an unclear speaker is asked, and the answer runs the command`() {
        val c = start()
        c.hear(Phrase("close my window", *unclear))
        assertTrue(sent.isEmpty())
        assertTrue(moved.isEmpty())
        assertTrue(journal.entries.value.any { it.command == "ask:which_window" })
        c.hear(Phrase("rear left", *unclear))
        assertEquals(listOf("后左打开0"), sent)
    }

    @Test fun `another command drops the open question`() {
        val c = start()
        c.hear(Phrase("close my window", *unclear))
        c.hear(Phrase("close the sunroof", *unclear))
        c.hear(Phrase("rear left", *unclear))
        assertEquals(listOf("天窗打开0"), sent)
    }

    @Test fun `a window opens only when the speed is known, from every seat`() {
        start().hear(Phrase("open my window", *rearRight))
        assertTrue(sent.isEmpty())
        assertTrue(journal.entries.value.any { it.outcome == VoiceJournalEntry.Outcome.BLOCKED })
    }

    @Test fun `without seat microphones my window is asked, a plain window stays the driver's`() {
        val c = start()
        c.hear(Phrase("close the window"))
        c.hear(Phrase("close my window"))
        assertEquals(listOf("主驾打开0"), sent)
    }

    @Test fun `with the option off nothing changes`() {
        val c = start(seatAware = false)
        c.hear(Phrase("close my window"))
        assertEquals(listOf("主驾打开0"), sent)
    }

    @Test fun `the agent is told where the speaker sits`() {
        start().hear(Phrase("why is my window so dirty", *rearRight))
        assertTrue(asked.single().contains("rear right"))
        assertTrue(journal.entries.value.none { it.transcript.contains("rear right") })
    }

    @Test fun `close it means the speaker's own last window`() {
        val c = start()
        c.hear(Phrase("close my window", *rearRight))
        c.hear(Phrase("close my window", *passenger))
        c.hear(Phrase("close it", *rearRight))
        c.hear(Phrase("close it", *passenger))
        assertEquals(listOf("后右打开0", "副驾打开0", "后右打开0", "副驾打开0"), sent)
        assertTrue(asked.isEmpty())
    }

    @Test fun `close it from an unclear seat asks when there are two windows`() {
        val c = start()
        c.hear(Phrase("close my window", *rearRight))
        c.hear(Phrase("close it", *unclear))
        assertEquals("one window, no doubt", 2, sent.size)
        c.hear(Phrase("close my window", *passenger))
        c.hear(Phrase("close it", *unclear))
        assertEquals(3, sent.size)
        c.hear(Phrase("passenger", *unclear))
        assertEquals("副驾打开0", sent.last())
    }

    @Test fun `close it with nothing before it goes to the agent, open it keeps the speed check`() {
        val c = start()
        c.hear(Phrase("close it", *rearRight))
        assertEquals(1, asked.size)
        c.hear(Phrase("close my window", *rearRight))
        c.hear(Phrase("open it", *rearRight))
        assertEquals(listOf("后右打开0"), sent)
        assertTrue(journal.entries.value.any { it.outcome == VoiceJournalEntry.Outcome.BLOCKED })
    }

    @Test fun `woken by voice the command in the same breath runs, for whoever called`() {
        val c = start(wokenFrom = SpeakerSeat.REAR_RIGHT)
        c.hear(Phrase("Hey BYD, close my window", *unclear))
        assertEquals(listOf("后右打开0"), sent)
        assertEquals(SpeakerSeat.REAR_RIGHT, moved.first())
    }

    @Test fun `the call alone waits for the command, talk after it is ignored`() {
        val c = start(wokenFrom = SpeakerSeat.PASSENGER)
        ignored(Phrase("Hey BYD.", *passenger))
        c.hear(Phrase("close my window", *passenger))
        // The first thing not understood is answered, the talk after it is not.
        c.hear(Phrase("so where shall we have dinner tonight", *passenger))
        ignored(Phrase("maybe at your mother's place then", *passenger))
        c.hear(Phrase("close it", *passenger))
        c.hear(Phrase("BYD close the sunroof", *passenger))
        assertEquals(listOf("副驾打开0", "副驾打开0", "天窗打开0"), sent)
        assertEquals(1, asked.size)
    }

    @Test fun `a false alarm followed by talk does nothing and says nothing`() {
        start(wokenFrom = SpeakerSeat.PASSENGER)
        ignored(Phrase("maybe we should call your mother tomorrow", *passenger))
        ignored(Phrase("she said the shop is closed", *passenger))
        assertTrue(journal.entries.value.isEmpty())
    }

    @Test fun `called by name an unknown request is still answered`() {
        val c = start(wokenFrom = SpeakerSeat.PASSENGER)
        c.hear(Phrase("Hey BYD, tell me something nice about Cairo", *passenger))
        assertEquals(1, asked.size)
    }

    @Test fun `an unknown request after the call alone is still answered`() {
        val c = start(wokenFrom = SpeakerSeat.PASSENGER)
        ignored(Phrase("Hey BYD.", *passenger))
        c.hear(Phrase("tell me something nice about Cairo", *passenger))
        assertEquals(1, asked.size)
    }

    @Test fun `an English call alone counts when the assistant is set to Arabic`() {
        val c = start(language = VoiceLanguage.AR, wokenFrom = SpeakerSeat.PASSENGER)
        ignored(Phrase("هاي بيبي وادي كبير", *passenger).apply { other = "Hey BYD" })
        c.hear(Phrase("اقفل شباكي", *passenger))
        assertEquals(listOf("副驾打开0"), sent)
    }

    @Test fun `a garbled call still runs the command`() {
        val c = start(wokenFrom = SpeakerSeat.PASSENGER)
        c.hear(Phrase("CY T close my window", *passenger))
        assertEquals(listOf("副驾打开0"), sent)
    }

    @Test fun `a don't after a garbled call is never dropped`() {
        start(wokenFrom = SpeakerSeat.PASSENGER)
        ignored(Phrase("CY don't close my window", *passenger))
        assertTrue(sent.isEmpty())
    }

    @Test fun `Arabic is understood while the assistant is set to English`() {
        start().hear(Phrase("Эfтахшабаки", *rearRight).apply { other = "اقفل شباكي" })
        assertEquals(listOf("后右打开0"), sent)
    }

    @Test fun `English is understood while the assistant is set to Arabic`() {
        start(language = VoiceLanguage.AR).hear(Phrase("كلوز ماي", *passenger).apply { other = "close my window" })
        assertEquals(listOf("副驾打开0"), sent)
    }

    @Test fun `a call the recognizer garbled still gets an answer to what follows`() {
        val c = start(wokenFrom = SpeakerSeat.DRIVER)
        ignored(Phrase("C Y T", *passenger))
        c.hear(Phrase("If tie ac", *passenger).apply { other = "افتحي الشباك" })
        assertTrue(journal.entries.value.any { it.outcome == VoiceJournalEntry.Outcome.BLOCKED }) // speed unknown here
        c.hear(Phrase("tell me something nice about Cairo", *passenger))
        assertEquals(1, asked.size)
        c.hear(Phrase("how are you", *passenger))
        assertEquals("chat:how_are_you", journal.entries.value.mapNotNull { it.command }.last { it.startsWith("chat") })
    }

    @Test fun `the window said to a woman, and small talk, in either language`() {
        val c = start(wokenFrom = SpeakerSeat.PASSENGER)
        c.hear(Phrase("Hi bYd if tasho back", *passenger).apply { other = "هاي بي وأي دي، اقفلي الشباك." })
        assertEquals(listOf("副驾打开0"), sent)
        c.hear(Phrase("How are you doing", *passenger))
        c.hear(Phrase("Из-за якамил и", *passenger).apply { other = "إزيك عامل إيه؟" })
        assertEquals(listOf("chat:how_are_you", "chat:how_are_you"), journal.entries.value.mapNotNull { it.command }.filter { it.startsWith("chat") })
        assertTrue(asked.isEmpty())
    }

    @Test fun `thanks between passengers is not answered`() {
        start(wokenFrom = SpeakerSeat.PASSENGER)
        ignored(Phrase("maybe we should call your mother tomorrow", *passenger))
        ignored(Phrase("thank you very much", *passenger))
    }

    @Test fun `navigate to a misheard place opens the map with the right name`() {
        start(wokenFrom = SpeakerSeat.DRIVER).hear(Phrase("Hey BYD, navigate to city stores.", *passenger))
        assertEquals(listOf("City Stars"), routes.map(PlaceNames::known))
        assertEquals("Navigate to City Stars", shown.last())
        assertTrue(asked.isEmpty())
    }

    @Test fun `talk about a route after a false alarm does not open the map`() {
        start(wokenFrom = SpeakerSeat.DRIVER)
        ignored(Phrase("take me to the airport she said", *passenger))
        assertTrue(routes.isEmpty())
    }

    @Test fun `misheard mirrors work, in English and through the Arabic reading, and the right words are shown`() {
        val c = start(wokenFrom = SpeakerSeat.DRIVER)
        c.hear(Phrase("Hey BYD, fooled the merrors.", *passenger))
        val first = journal.entries.value.last()
        assertEquals("Fold the mirrors", shown.last().trimEnd('.'))
        assertTrue(first.command.orEmpty().contains("mirror"))
        c.hear(Phrase("If tahil mirad", *passenger).apply { other = "افتح مراد" })
        assertEquals("افتح المرايات", shown.last())
        assertTrue(asked.isEmpty())
    }

    @Test fun `after a miss the same words again are heard, other talk is not`() {
        val c = start(wokenFrom = SpeakerSeat.DRIVER)
        c.hear(Phrase("Hey BYD, make the thing purple", *passenger))
        c.hear(Phrase("make the thing purple please", *passenger))
        assertEquals(2, asked.size)
        ignored(Phrase("he said he would call tomorrow", *passenger))
    }

    @Test fun `a risky guess is asked first, yes runs it and no does not`() {
        val c = start(wokenFrom = SpeakerSeat.DRIVER)
        c.hear(Phrase("Hey BYD, open the trunck", *passenger))
        assertTrue(sent.isEmpty())
        assertEquals("ask:did_you_say", journal.entries.value.mapNotNull { it.command }.last { it.startsWith("ask") })
        c.hear(Phrase("no", *passenger))
        assertTrue(sent.isEmpty())
        c.hear(Phrase("open the trunck", *passenger))
        c.hear(Phrase("yes", *passenger))
        assertEquals("trunk_open", journal.entries.value.first().command) // newest first
    }

    @Test fun `I'm hot asks the temperature, then the seat`() {
        val c = start(wokenFrom = SpeakerSeat.PASSENGER)
        c.hear(Phrase("Hey BYD, I'm hot", *passenger))
        assertTrue(sent.isEmpty())
        c.hear(Phrase("twenty two", *passenger))
        assertEquals("设置温度22", sent.last())
        c.hear(Phrase("yes please", *passenger))
        assertEquals("副驾座椅通风2档", sent.last())
        assertTrue(asked.isEmpty())
    }

    @Test fun `no to both leaves everything, another command still works`() {
        val c = start(wokenFrom = SpeakerSeat.DRIVER)
        c.hear(Phrase("Hey BYD, I'm cold", *passenger))
        c.hear(Phrase("no", *passenger))
        c.hear(Phrase("no thanks", *passenger))
        assertTrue(sent.isEmpty())
        c.hear(Phrase("I'm cold", *passenger))
        c.hear(Phrase("the window is foggy", *passenger))
        assertEquals(listOf("吹前挡"), sent.toList())
    }

    @Test fun `a command inside a longer sentence runs when it was said to us`() {
        val c = start(wokenFrom = SpeakerSeat.PASSENGER)
        c.hear(Phrase("Hey BYD, man it is loud today, close my window for a bit my friend", *passenger))
        assertEquals("close my window".lowercase(), shown.last().lowercase())
        assertEquals(1, sent.size)
        c.hear(Phrase("Hey BYD, I am driving and the window is foggy I can hardly see", *passenger))
        assertEquals("吹前挡", sent.last())
    }

    @Test fun `what failed on the drive, stop and the AC at 24, works`() {
        val c = start(wokenFrom = SpeakerSeat.DRIVER)
        c.hear(Phrase("Hey BYD, open the sunshade", *passenger))
        c.hear(Phrase("ستوب.", *passenger).apply { other = "ستوب." })
        assertEquals("遮阳帘停止", sent.last())
        c.hear(Phrase("Stop.", *passenger))
        assertEquals("遮阳帘停止", sent.last())
        c.hear(Phrase("Hey BYD, set the AC at 24 degrees and close then.", *passenger))
        assertEquals("设置温度24", sent.last())
        c.hear(Phrase("Set the AC at 22 degrees.", *passenger))
        assertEquals("设置温度22", sent.last())
        assertTrue(asked.isEmpty())
    }

    @Test fun `what failed in the parked test works`() {
        val c = start(wokenFrom = SpeakerSeat.DRIVER)
        c.hear(Phrase("Hey BYD, close my window", *passenger))
        listOf("Fool the mitters" to "فول ذا ميرورز.", "Fooled the matters" to "فولد ذا ميرورز.", "Foo da mee us" to "فولد ذا ميرورز.").forEach { (en, ar) ->
            c.hear(Phrase(en, *passenger).apply { other = ar })
            assertEquals(en, "Fold the mirrors", shown.last())
            assertEquals("mirrors_fold", journal.entries.value.first().command)
        }
        ignored(Phrase("ID.", *passenger).apply { other = "هيبي وادي." }) // a second call, no failed command
        c.hear(Phrase("Navigate to t te stores", *passenger))
        assertEquals("City Stars", PlaceNames.known(routes.last()))
        c.hear(Phrase("close any seat heating", *passenger))
        assertEquals(listOf("主驾座椅加热关闭", "副驾座椅加热关闭"), sent.takeLast(2))
    }

    @Test fun `talk about commands, conditions and other seats run nothing`() {
        val c = start(wokenFrom = SpeakerSeat.DRIVER)
        listOf("he said open the window for the baby", "when we arrive open the window okay", "man open the window on the left for him",
            "so please don't open the window now", "yesterday I had to close the windows myself").forEach { c.hear(Phrase("Hey BYD, $it", *passenger)) }
        assertTrue(sent.toString(), sent.isEmpty())
        c.hear(Phrase("Hey BYD, we have bags so open the trunk my friend", *passenger))
        assertTrue(sent.toString(), sent.isEmpty())
        assertEquals("ask:did_you_say", journal.entries.value.first().command)
    }

    private companion object {
        const val FRAMES = 12
    }
}
