package com.bydmate.app.voice

import android.content.Context
import com.bydmate.app.agent.AgentOrchestrator
import com.bydmate.app.agent.AgentResult
import com.bydmate.app.data.automation.ActionDispatcher
import com.bydmate.app.data.automation.DispatchResult
import com.bydmate.app.data.local.entity.ActionDef
import com.bydmate.app.util.appStringsOver
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.util.Collections

/** The spoken greeting, and phrases only the meaning model can read. */
class VoiceControllerMeaningTest {

    private val events = MutableSharedFlow<ContinuousAsrEvent>(extraBufferCapacity = 16)
    private val asr = object : ContinuousAsr {
        override fun isReady() = true
        override fun transcribe(pcm: Flow<ShortArray>): Flow<ContinuousAsrEvent> = events
    }
    private val sent: MutableList<String> = Collections.synchronizedList(mutableListOf())
    private val asked: MutableList<String> = Collections.synchronizedList(mutableListOf())
    private val said: MutableList<String> = Collections.synchronizedList(mutableListOf())
    private val meanings = HashMap<String, MeaningGuess>()
    private val earcon = mockk<VoiceEarcon>(relaxed = true)
    private val tts = mockk<TtsEngine>(relaxed = true) {
        every { speaking } returns MutableStateFlow(false)
        every { audible() } returns false
        every { speak(any()) } answers { said += firstArg<String>(); true }
    }
    private val agent = mockk<AgentOrchestrator>(relaxed = true)
    private var controller: VoiceController? = null

    @After fun tearDown() {
        controller?.takeIf { it.sessionActive() }?.onPttPressed()
    }

    private fun start(
        language: VoiceLanguage = VoiceLanguage.EN,
        woken: Boolean = false,
        voice: Boolean = true,
        internetAgent: Boolean = false,
    ): VoiceController {
        val capture = mockk<AudioCapture>(relaxed = true)
        every { capture.captureSession(any(), any<(ShortArray) -> Any?>()) } returns emptyFlow()
        val dispatcher = mockk<ActionDispatcher>(relaxed = true)
        coEvery { dispatcher.dispatch(any<ActionDef>(), any()) } answers {
            sent += firstArg<ActionDef>().command
            DispatchResult(true)
        }
        coEvery { agent.expectsFollowUp() } returns false
        coEvery { agent.mayAnswer() } returns internetAgent
        coEvery { agent.ask(any(), any(), any()) } answers {
            asked += firstArg<String>()
            AgentResult.Disabled
        }
        val gate = mockk<VoiceGate>()
        every { gate.isEnabled() } returns true
        every { gate.vehicleSnapshot() } returns mockk(relaxed = true)
        every { gate.ttsEnabled() } returns voice
        every { gate.closeAfterCommand() } returns false
        every { gate.seatAware() } returns false
        every { gate.wakeWord() } returns woken
        every { gate.spokenPrompt() } returns true
        val resolver = mockk<VoiceAutomationResolver>()
        coEvery { resolver.match(any()) } returns null
        val context = mockk<Context>(relaxed = true)
        return VoiceController(capture, dispatcher, earcon, gate, mockk(relaxed = true), resolver, agent,
            context, tts, VoiceJournal(), asr,
            agentIdentity = { AgentIdentity("", AgentPersona.NAVIGATOR, language = language) },
            ttsModelManager = mockk(relaxed = true), ruStressMarker = RuStressMarker { null },
            selectedTtsVoice = { TtsVoiceCatalog.byId("dmitri") }, appStrings = appStringsOver(context),
        ).also {
            it.useMeaning(object : MeaningReader {
                override fun warmUp() = Unit
                override fun read(text: String) = meanings[text]
            })
            controller = it
            if (woken) assertTrue(it.onWakeWord(null)) else it.onPttPressed()
            until("listening") { events.subscriptionCount.value > 0 }
        }
    }

    private fun until(what: String, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 10_000
        while (!condition()) {
            if (System.currentTimeMillis() > deadline) fail("never: $what; said=$said sent=$sent asked=$asked")
            Thread.sleep(5)
        }
    }

    private fun VoiceController.hear(text: String, other: String? = null) {
        events.tryEmit(ContinuousAsrEvent.SpeechStart)
        events.tryEmit(ContinuousAsrEvent.Utterance(text, other?.let { { it } }))
        Thread.sleep(60)
        until("routed $text") { routingJobForTest() == null }
        Thread.sleep(40)
    }

    private val greeting = VoiceController.howCanIHelp(VoiceLanguage.EN)

    @Test fun `the button is answered with words, not a beep`() {
        start()
        assertEquals(listOf(greeting), said)
        verify(exactly = 0) { earcon.ok() }
    }

    @Test fun `without a voice the beep stays`() {
        start(voice = false)
        assertEquals(emptyList<String>(), said)
        verify(exactly = 1) { earcon.ok() }
    }

    @Test fun `a call alone is answered, a call with a command is not talked over`() {
        val c = start(woken = true)
        assertEquals("quiet at the wake-up itself", emptyList<String>(), said)
        c.hear("Hey BYD open the window")
        assertEquals(listOf("主驾打开100"), sent)
        assertTrue("$said", greeting !in said)
        c.hear("Hey BYD")
        assertTrue("$said", greeting in said)
    }

    @Test fun `a command right after the call silences the greeting`() {
        val c = start(woken = true)
        events.tryEmit(ContinuousAsrEvent.SpeechStart)
        events.tryEmit(ContinuousAsrEvent.Utterance("Hey BYD"))
        until("called") { c.routingJobForTest() != null }
        events.tryEmit(ContinuousAsrEvent.SpeechStart)
        until("done") { c.routingJobForTest() == null }
        Thread.sleep(100)
        assertEquals(emptyList<String>(), said)
    }

    @Test fun `a sure meaning is done`() {
        meanings["it smells in here"] = MeaningGuess("window_open", 0.9f)
        start().hear("it smells in here")
        assertEquals(listOf("主驾打开100"), sent)
        assertEquals(emptyList<String>(), asked)
    }

    @Test fun `an unsure one is asked about, yes does it`() {
        meanings["it smells in here"] = MeaningGuess("window_open", 0.4f)
        val c = start()
        c.hear("it smells in here")
        assertEquals(emptyList<String>(), sent)
        assertEquals("Should I open your window?", said.last())
        c.hear("Yes.")
        assertEquals(listOf("主驾打开100"), sent)
        c.hear("Yes.")
        assertEquals("the question is settled", listOf("主驾打开100"), sent)
    }

    @Test fun `our own question heard back does not use up the yes`() {
        meanings["my bags go in the back"] = MeaningGuess("trunk_open", 0.99f)
        val c = start()
        c.hear("my bags go in the back")
        c.hear(said.last())
        assertEquals(emptyList<String>(), sent)
        c.hear("yes")
        assertEquals(1, sent.size)
    }

    @Test fun `no leaves it, another command replaces it`() {
        meanings["my bags go in the back"] = MeaningGuess("trunk_open", 0.99f)
        val c = start()
        c.hear("my bags go in the back")
        c.hear("no")
        assertEquals(emptyList<String>(), sent)
        assertEquals("Okay.", said.last())
        c.hear("my bags go in the back")
        c.hear("close the window")
        c.hear("yes")
        assertEquals(listOf("主驾打开0"), sent)
    }

    @Test fun `repeating the question's words does it, except for the trunk`() {
        meanings["what a smell"] = MeaningGuess("window_open", 0.4f)
        meanings["my bags go in the back"] = MeaningGuess("trunk_open", 0.99f)
        val c = start()
        c.hear("what a smell")
        c.hear("open your window")
        val windows = sent.size
        c.hear("my bags go in the back")
        c.hear("open the trunk")
        assertEquals("a stray echo opens nothing", windows, sent.size)
    }

    @Test fun `an Arabic yes reaches it through the other recognizer`() {
        meanings["it smells in here"] = MeaningGuess("window_open", 0.4f)
        val c = start()
        c.hear("it smells in here")
        c.hear("I wa", other = "أيوه")
        assertEquals(listOf("主驾打开100"), sent)
    }

    @Test fun `the other recognizer's text is read too`() {
        meanings["el go nar"] = MeaningGuess("chat", 0.1f)
        meanings["الجو نار"] = MeaningGuess("cooler", 0.8f)
        start().hear("el go nar", other = "الجو نار")
        assertEquals(1, sent.size)
    }

    @Test fun `don't open it is understood and nothing moves`() {
        val c = start()
        c.hear("don't open the window")
        assertEquals("Okay, I'll leave it.", said.last())
        c.hear("m", other = "متفتحش الشباك.")
        assertEquals("حاضر، مش هعمل حاجة.", said.last())
        assertEquals(emptyList<String>(), sent)
        assertEquals(emptyList<String>(), asked)
    }

    @Test fun `one letter of noise is not answered`() {
        val c = start()
        val before = said.toList()
        c.hear("O")
        assertEquals(before, said.toList())
        assertEquals(emptyList<String>(), asked)
    }

    @Test fun `thank you is answered and ends the session`() {
        val c = start(voice = false)
        c.hear("Okay thank you")
        until("closed") { !c.sessionActive() }
    }

    @Test fun `how are you is answered even when the call itself was not written down`() {
        val c = start(woken = true)
        c.hear("How are you doing")
        assertTrue("$said", said.any { "doing great" in it || "Where are we going" in it })
    }

    @Test fun `stop the sunroof stops it`() {
        start().hear("Stop the sunroof")
        assertEquals(listOf("天窗停止"), sent)
    }

    @Test fun `never the opposite of what was said`() {
        meanings["please never open that window"] = MeaningGuess("window_open", 0.99f)
        start().hear("please never open that window")
        assertEquals(emptyList<String>(), sent)
    }

    @Test fun `talk is answered after a button and ignored later in a wake-up`() {
        meanings["mum said dinner is ready"] = MeaningGuess("ignore", 0.9f)
        val pressed = start()
        pressed.hear("mum said dinner is ready")
        assertEquals("said it did not understand", 1, asked.size)
        pressed.onPttPressed()
        until("stopped") { !pressed.sessionActive() && events.subscriptionCount.value == 0 }
        said.clear()
        val woken = start(woken = true)
        woken.hear("Hey BYD open the window")
        said.clear()
        woken.hear("mum said dinner is ready")
        assertEquals(emptyList<String>(), said)
        assertEquals(1, asked.size)
    }

    @Test fun `with the internet agent on only a sure command goes ahead of it`() {
        meanings["it smells in here"] = MeaningGuess("window_open", 0.4f)
        meanings["let me breathe"] = MeaningGuess("window_open", 0.9f)
        val c = start(internetAgent = true)
        c.hear("it smells in here")
        assertEquals(listOf("it smells in here"), asked)
        c.hear("let me breathe")
        assertEquals(listOf("主驾打开100"), sent)
        assertEquals(1, asked.size)
    }
}
