package com.bydmate.app.voice

import android.content.Context
import android.util.Log
import com.bydmate.app.agent.AgentOrchestrator
import com.bydmate.app.agent.AgentResult
import com.bydmate.app.agent.AgentTools
import com.bydmate.app.agent.AgentTrace
import com.bydmate.app.agent.DriverMemory
import com.bydmate.app.voice.online.TtsRouter
import com.bydmate.app.voice.online.effectiveTtsSource
import com.bydmate.app.data.automation.ActionDispatcher
import com.bydmate.app.data.automation.AutomationEngine
import com.bydmate.app.data.automation.VoiceFireResult
import com.bydmate.app.R
import com.bydmate.app.data.local.entity.ActionDef
import com.bydmate.app.data.vehicle.RoofShade
import com.bydmate.app.diagnostics.Trace
import com.bydmate.app.diagnostics.TraceArea
import com.bydmate.app.ui.overlay.ListeningOverlay
import com.bydmate.app.util.AppStrings
import com.bydmate.app.util.appLocalizedContext
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
@Suppress("LargeClass") // the whole voice session: capture marks, ASR events, routing, agent turns
class VoiceController @Inject @Suppress("LongParameterList") constructor( // Hilt-injected dependencies
    private val audioCapture: AudioCapture,
    private val actionDispatcher: ActionDispatcher,
    private val earcon: VoiceEarcon,
    private val gate: VoiceGate,
    private val automationEngine: AutomationEngine,
    private val automationResolver: VoiceAutomationResolver,
    private val agentOrchestrator: AgentOrchestrator,
    @ApplicationContext private val context: Context,
    private val ttsEngine: TtsEngine,
    private val journal: VoiceJournal,
    private val continuousAsr: ContinuousAsr,
    agentIdentity: () -> AgentIdentity,
    private val ttsModelManager: TtsModelManager,
    private val ruStressMarker: RuStressMarker,
    private val selectedTtsVoice: () -> TtsVoice,
    private val appStrings: AppStrings,
    private val echoFilter: SelfEchoFilter = SelfEchoFilter(),
    private val autoVoiceDuck: AutoVoiceDuck = AutoVoiceDuck.OFF,
) {
    /** The language of the phrase being answered when it is not the configured one ("English and Arabic
     *  together"): the answer is given in it. */
    @Volatile private var turnLanguage: VoiceLanguage? = null
    private val agentIdentity: () -> AgentIdentity = {
        val configured = agentIdentity()
        turnLanguage?.let { configured.copy(language = it) } ?: configured
    }

    // Method injection, like AgentTools.injectSplit: keeps every existing constructor call intact.
    // The offline «домой» and «открой навигатор» run the agent's own navigation code through it.
    private lateinit var agentTools: AgentTools

    @Inject
    internal fun injectAgentTools(tools: AgentTools) {
        agentTools = tools
    }

    // Method injection too; null in tests that do not care, so the session start just skips it.
    @Volatile private var voiceModelDownloads: VoiceModelDownloads? = null

    @Inject
    internal fun injectVoiceModelDownloads(downloads: VoiceModelDownloads) {
        voiceModelDownloads = downloads
    }

    @Volatile private var voiceSamples: VoiceSamples? = null

    @Inject
    internal fun injectVoiceSamples(samples: VoiceSamples) {
        voiceSamples = samples
    }

    @Volatile private var driverMemory: DriverMemory? = null

    @Inject
    internal fun injectDriverMemory(memory: DriverMemory) {
        driverMemory = memory
    }

    // Process-lifetime scope (@Singleton): intentionally never cancelled.
    private val scope = CoroutineScope(SupervisorJob())
    private val _state = MutableStateFlow<VoiceUiState>(VoiceUiState.Idle)
    val state: StateFlow<VoiceUiState> = _state.asStateFlow()

    // Continuous session indicator (Wave B), consumed by the listening-widget UI. Distinct from
    // [state], which flashes each utterance's terminal outcome and resets independently.
    private val _listening = MutableStateFlow(false)
    val listening: StateFlow<Boolean> = _listening.asStateFlow()

    private val busy = AtomicBoolean(false)
    @Volatile private var sessionJob: Job? = null
    // Android 10 head units: the press is waiting for the ASR warm-up (startContinuousSessionWhenWarm).
    @Volatile private var warmupJob: Job? = null
    @Volatile private var routingJob: Job? = null
    @Volatile private var cancellableAskJob: Job? = null
    // Busy drops are Log.i-only by contract (no journal/earcon/state change), so tests have no
    // observable signal that the sequential collect consumed a dropped utterance; this counter
    // is that signal. @Volatile: written by the collect coroutine, read from the test thread.
    @Volatile private var droppedWhileBusy = 0

    /** The utterance being routed: when routing started (dispatch latency in the journal) and,
     *  once no local resolver claimed it, why it went to the agent. Routing is sequential (one
     *  routingJob at a time), so a single slot is enough. [heardId] is its trace event, the
     *  cause of everything the turn does. */
    private data class Turn(val startedAtMs: Long = 0L, val agentReason: String? = null, val heardId: Long = 0L,
        val seat: SpeakerSeat? = null)
    @Volatile private var turn = Turn()

    // Trace event of the running continuous session, and why it is being stopped.
    @Volatile private var sessionTraceId = 0L
    @Volatile private var stopReason: String? = null

    /**
     * Returns true when any voice session is active: the continuous GigaAM session (sets both
     * _listening and busy for its whole duration), or the brief window the "model not ready"
     * branch of onPttPressed() holds busy while it journals and announces the failure.
     * Used by VoiceAutomationActions to gate speak/agent_query actions.
     */
    fun sessionActive(): Boolean = listening.value || busy.get()

    /** Test seams, same rationale as [lastSpeakingSeenMs]: deterministic await conditions
     *  instead of fixed sleeps, no public API surface added. */
    internal fun routingJobForTest(): Job? = routingJob
    internal fun droppedWhileBusyForTest(): Int = droppedWhileBusy
    internal fun warmupJobForTest(): Job? = warmupJob
    // Hard-stop contract: orb press (stopContinuousSession) cancels routingJob immediately.
    // A vehicle-write unit that has already started runs to completion regardless — VehicleApiImpl
    // wraps composite (window fan-out, fridge preset) and seat (switch+level) write sequences in
    // withContext(NonCancellable), so a cancellation mid-sequence can never leave the car
    // half-commanded. processingUtterance is retained as a flag for the busy-drop path.
    @Volatile private var processingUtterance = false
    private val stopRequested = AtomicBoolean(false)
    // Playback window of the continuous session: while our own TTS is audible and for
    // TTS_ECHO_GRACE_MS after it, the mic hears the agent's voice too, and the car has no working
    // echo cancellation. Frames captured in the window never reach the recognizer: the echo would
    // open a VAD segment, and a driver answering without a pause would be glued into it and lost
    // with it. Stamped two ways:
    // (1) at call time, right after ttsEngine.speak() returns true (announce()/agent answer) --
    // this is the floor, since we always know when we start our own TTS, and it also covers a
    // short utterance that starts AND ends entirely between two mic frames, which would otherwise
    // never be observed. speak() returning false (blank text, or engine not ready -- e.g. voice
    // not downloaded) means no audio was actually enqueued, so no stamp: a playback window for a
    // no-op would swallow the start of the user's next phrase for nothing.
    // (2) in the capture-time frame mark for every frame where ttsEngine.audible() reads
    // true, which extends the stamp across longer utterances (no collect()-based watcher --
    // collecting a StateFlow can conflate a fast true->false->true transition away, silently
    // missing a window; reading .value per frame always reflects that exact instant).
    // inPlaybackWindow() stays true for TTS_ECHO_GRACE_MS after this timestamp.
    // 0 outside a continuous session -- inPlaybackWindow() then always reports false, so the legacy
    // one-shot path (whose mic already closed before it speaks) is never affected.
    // internal (not private): lets tests await the exact moment either stamp fires as a
    // deterministic condition, instead of a fixed sleep -- no public API surface added.
    @Volatile internal var lastSpeakingSeenMs: Long = 0L

    // Test seam: the clock of the playback window.
    internal var clock: () -> Long = System::currentTimeMillis

    // Session auto-close waiting for the reply to end (play_music, the close-after-command toggle,
    // the driver's own request); a new phrase cancels all but play_music.
    // One pending close at a time: reason and job live in one holder.
    private class PendingClose(val reason: String, val job: Job)
    @Volatile private var pendingClose: PendingClose? = null

    // After a terminal state (Done/NotUnderstood/Blocked) the voice UI state auto-returns to Idle
    // so it never sticks (the "не распознал" red used to stay forever). Kept short so it
    // feels instant. resetGen invalidates a pending reset once a newer session owns the state
    // machine; the busy check stops a stale reset from firing mid-session.
    @Volatile private var resetJob: Job? = null
    private val resetGen = AtomicInteger(0)
    // Test seam — overridable so unit tests need not wait the full delay.
    internal var idleResetDelayMs: Long = IDLE_RESET_DELAY_MS

    // Wave D2: the orb dialog block ("Ты: …" / "Агент: …") is cleared this long after the spoken
    // answer finishes (or after it is shown, if TTS is off). Overridable so unit tests need not wait
    // the full 6s -- mirrors idleResetDelayMs above.
    internal var dialogClearDelayMs: Long = DIALOG_CLEAR_MS

    // Pending orb-dialog clear scheduled after a terminal answer; cancelled by a new utterance so the
    // block never collapses mid-conversation. Only ever touched from scheduleClear/cancelScheduledClear.
    @Volatile private var clearJob: Job? = null

    // Test seams — real impl shows/updates/hides the persistent "Слушаю"/"Думаю" pill for the
    // whole continuous-session lifetime (Wave B indication).
    internal var showListeningOverlay: suspend (String) -> Unit = { text -> ListeningOverlay.show(context, text) }
    internal var updateListeningOverlay: (String) -> Unit = { text -> ListeningOverlay.update(text) }
    internal var hideListeningOverlay: () -> Unit = { ListeningOverlay.hide() }

    // Test seams — the running orb dialog block (Wave D2): the recognized user phrase ("Ты: …"),
    // the agent/command answer ("Агент: …"), and clearing both. All three are no-op-safe when the
    // orb is not shown (they only mutate state the dialog window observes). Mirror the overlay seams.
    internal var showHeardHook: (String) -> Unit = { text -> ListeningOverlay.showHeard(text) }
    internal var showAnswerHook: (String) -> Unit = { text -> ListeningOverlay.showAnswer(text) }
    internal var clearDialogHook: () -> Unit = { ListeningOverlay.clearDialog() }
    internal var moveOverlayHook: (SpeakerSeat) -> Unit = { seat -> ListeningOverlay.moveTo(seat) }

    // "Open my window" from a seat the microphones could not tell: the phrase waits for the answer
    // to "Which window?". The next phrase takes it, whatever it is.
    private data class PendingWindow(val phrase: String, val untilMs: Long)
    @Volatile private var pendingWindow: PendingWindow? = null

    // "Should I open the trunk?" waits for a yes. The next phrase settles it, whatever it is.
    private data class PendingOffer(val label: String, val seat: SpeakerSeat, val question: String, val untilMs: Long,
        /** The guessed sentence to run on a yes, and its language, when it is no [label] of the meaning model. */
        val sentence: String? = null, val language: VoiceLanguage? = null)
    @Volatile private var pendingOffer: PendingOffer? = null

    /** "I'm hot": [seatNext] false waits for the temperature, true for a yes or no about the seat. */
    private data class PendingComfort(val feeling: Comfort.Feeling, val seat: SpeakerSeat, val language: VoiceLanguage?,
        val seatNext: Boolean, val untilMs: Long)
    @Volatile private var pendingComfort: PendingComfort? = null

    @Volatile private var meaning: MeaningReader? = null

    @Inject
    internal fun injectMeaning(model: MeaningModel) = useMeaning(model)

    internal fun useMeaning(reader: MeaningReader) {
        meaning = reader
    }

    // "How can I help?" was handed to the voice and nothing of it was heard yet.
    @Volatile private var promptWaiting = false

    /** Phrases begun in all sessions: tells whether anybody spoke meanwhile. */
    @Volatile private var speechStarts = 0
    @Volatile private var speechStartsAtPhrase = 0

    // Two wordings of the same small talk take turns.
    private var chatTurn = 0

    // What "close it" means, by speaker. Outlives a session: "Hey BYD, close it" starts a new one.
    private val recentTargets = RecentTargets()

    /** A session started by the wake phrase: nobody pressed anything, so it must not listen long, nor
     *  answer the talk in the car. [seat] is who called; [called] until their first phrase is done. */
    private class WakeCall(val seat: SpeakerSeat?) {
        @Volatile var called = true

        /** The recognizer wrote the name down too, so it was no false alarm. */
        @Volatile var confirmed = false
        @Volatile var usefulAtMs = 0L

        /** Phrases not understood since the last useful one. The first is answered, the rest is talk. */
        @Volatile var misses = 0
        val again = SecondTry()

        fun missed(readings: List<String>, nowMs: Long) {
            misses++
            again.missed(readings, nowMs)
        }

        /** The first phrase holds the call itself, whatever the recognizer made of it. */
        fun takesAsCall(phrase: String): Boolean =
            (called && !confirmed && WakePhrase.isOnlyCall(phrase)).also { if (it) confirmed = true }
    }
    @Volatile private var wakeCall: WakeCall? = null

    /** One recognized phrase and what is known about how it was heard. [clipped]: it was already being
     *  spoken when the microphone opened after our own reply, so its beginning is missing. */
    private class Phrase(
        val text: String,
        val decodeMs: Long,
        val capturedAtMs: Long?,
        val seat: SpeakerSeat?,
        val other: (() -> String)?,
        val clipped: Boolean,
    )

    /** Speak a short phrase for every session outcome (not only agent answers).
     *  Overlay text stays detailed; the spoken phrase is terse for the road. */
    private suspend fun announce(overlay: String, spoken: String, done: Boolean = false) {
        // Hard stop gate: never start a new announcement after the orb went off — the callers'
        // runCatching wrappers swallow the cancellation that would otherwise stop this path.
        // coroutineContext.isActive is the per-turn mark: a cancelled routing turn stays
        // cancelled even after a following session has reset the global stopRequested flag.
        if (stopRequested.get() || !currentCoroutineContext().isActive) return
        var didSpeak = false
        if (gate.ttsEnabled()) {
            // Stamp at the moment we ourselves start TTS, not only from the mic filter's
            // per-frame read of ttsEngine.speaking: a short utterance that starts AND ends
            // entirely between two mic frames (see lastSpeakingSeenMs above) would otherwise
            // never get stamped at all, since speaking never reads true on any frame. Only
            // stamp when speak() actually enqueued playback -- see lastSpeakingSeenMs above.
            val identity = agentIdentity()
            val phrase = if (identity.language == VoiceLanguage.RU) {
                identity.persona.spokenPhrase(spoken, gender = identity.gender)
            } else {
                PersonaPhrases.say(spoken, identity.persona, identity.language) ?: identity.language.outcome(spoken) ?: spoken
            }
            if (runCatching { ttsEngine.speak(phrase) }.getOrDefault(false)) {
                noteOwnSpeech(phrase)
                didSpeak = true
            }
        }
        // Orb dialog: mirror the detailed overlay text into the "Агент: …" row, then arm the clear.
        // Placed here so every announce() terminal (command outcomes + agent Disabled/Error) feeds the
        // orb; the agent Answer branch, which does not call announce(), does the same two calls itself.
        showAnswerHook(overlay)
        scheduleClear(overlay, didSpeak)
        if (done) closeAfterCommand(overlay, didSpeak)
    }

    /** Everything the agent hands to TTS: the echo filter's memory and the playback-window stamp
     *  (see [lastSpeakingSeenMs]). */
    private fun noteOwnSpeech(text: String) {
        echoFilter.noteSpoken(text)
        lastSpeakingSeenMs = clock()
    }

    /** Records one journal entry + matching logcat lines for a terminal voice-session outcome.
     *  The Chinese command string (if any) belongs only in [logMsg], never in the entry — its
     *  fields stay user-displayable for the debug journal screen. An entry with [asrMs] belongs
     *  to a routed utterance and gets its dispatch latency stamped here. */
    private fun record(entry: VoiceJournalEntry, logMsg: String) {
        val startedAt = turn.startedAtMs
        val e = if (entry.asrMs != null && startedAt > 0L) entry.copy(dispatchMs = entry.timestampMs - startedAt) else entry
        journal.add(e)
        Log.i(TAG, logLine(e))
        Log.i(TAG, logDetail(logMsg))
        Trace.event(TraceArea.VOICE, "result", "route" to e.route.code, "outcome" to e.outcome, "reason" to e.refusal,
            by = if (e.asrMs != null) turn.heardId else null)
    }

    /** Supertonic voices need a side-loaded dictionary for uppercase stress marking. This runs
     *  out-of-band so a missing network/dict never blocks recognition; [TtsModelManager] itself
     *  no-ops when the file is already present and fails soft when it cannot be fetched. */
    private fun ensureSupertonicStressDict() {
        val voice = runCatching { selectedTtsVoice() }.getOrDefault(TtsVoiceCatalog.byId(TtsModelManager.DEFAULT_VOICE_ID))
        if (voice.engine != TtsVoiceEngine.SUPERTONIC) return
        scope.launch {
            if (ttsModelManager.ensureStressDict(voice)) ruStressMarker.preload()
        }
    }

    /** PTT toggle (Wave B): no session running -> start one (continuous GigaAM session when the
     *  model is ready, whatever the app language: voice is always Russian), else report the
     *  missing model without starting a session (#87); a continuous session already listening
     *  -> stop it immediately (barge-in stops TTS too). */
    fun onPttPressed() {
        val ptt = Trace.event(TraceArea.USER, "ptt", "listening" to _listening.value)
        if (!gate.isEnabled()) {
            Trace.event(TraceArea.VOICE, "ptt-ignored", "reason" to "voice-off", by = ptt)
            return
        }
        // Android 10 head units: the warm-up job starts the session off the main thread. Until it
        // is done a press is dropped: the session may already be listening while its job is not
        // assigned yet, and a stop would miss it.
        if (warmupJob?.isActive == true) {
            Trace.event(TraceArea.VOICE, "ptt-ignored", "reason" to "warming", by = ptt)
            return
        }
        if (_listening.value) {
            if (runCatching { ttsEngine.audible() }.getOrDefault(false)) {
                bargeInPlayback(ptt)
            } else {
                stopContinuousSession("ptt")
            }
            return
        }
        if (continuousAsr.isReady()) {
            if (continuousAsr.requiresWarmBeforeListening() && !continuousAsr.isWarm()) {
                startContinuousSessionWhenWarm(ptt)
            } else {
                startContinuousSession(ptt)
            }
        } else {
            // ASR not ready (on-device recognition model or shared VAD missing): preserve the
            // degraded UX -- overlay + journal ERROR.
            if (!busy.compareAndSet(false, true)) return
            // A prior continuous-session hard stop (stopContinuousSession()) leaves stopRequested
            // set; only startContinuousSession() used to clear it. Without this reset, announce()
            // below would silently suppress this branch's overlay+speech forever for a user who
            // can never start a continuous session again to reset the flag (I-1).
            stopRequested.set(false)
            val identity = agentIdentity()
            val msg = appStrings.get(R.string.voice_error_model_missing)
            // The message is in the UI language; only Russian speaks it verbatim, other voice
            // languages speak their own terse failed phrase.
            val spoken = if (identity.language == VoiceLanguage.RU) msg else identity.language.failed
            _state.value = VoiceUiState.NotUnderstood("")
            record(
                VoiceJournalEntry(transcript = "", route = VoiceJournalEntry.Route.REFUSED, detail = "",
                    outcome = VoiceJournalEntry.Outcome.ERROR, reason = msg, refusal = VoiceRefusal.MODEL_MISSING),
                "ASR model not ready"
            )
            busy.set(false)
            scheduleIdleReset()
            scope.launch { announce(msg, spoken) }
        }
    }

    /** "Hey BYD" was heard from [seat]. False when no session can start now. */
    internal fun onWakeWord(seat: SpeakerSeat?): Boolean {
        val starting = _listening.value || warmupJob?.isActive == true
        if (starting || !gate.isEnabled() || !continuousAsr.isReady()) return false
        val id = Trace.event(TraceArea.USER, "wake-word")
        startContinuousSession(id, WakeCall(seat))
        return _listening.value
    }

    /** Android 10 head units (see [ContinuousAsr.requiresWarmBeforeListening]): the start cue and
     *  the mic wait until the recognizer and the VAD are built, or the driver's first words go
     *  to a mic that is not open yet. The pill answers the press at once in its "Думаю" look.
     *  A warm-up that could not finish still starts the session: its own build then either
     *  works or reports the failure the usual way. */
    private fun startContinuousSessionWhenWarm(cause: Long) {
        warmupJob = scope.launch(Dispatchers.IO) {
            runCatching { showListeningOverlay(appStrings.get(R.string.voice_thinking)) }
            val startedMs = System.currentTimeMillis()
            runCatching { continuousAsr.warmUp() }
            val waitedMs = System.currentTimeMillis() - startedMs
            val warm = continuousAsr.isWarm()
            Log.i(TAG, "warm-up before listening: ${waitedMs}ms warm=$warm")
            Trace.event(TraceArea.VOICE, "warm-wait", "ms" to waitedMs, "warm" to warm, by = cause)
            if (gate.isEnabled()) {
                runCatching { updateListeningOverlay(appStrings.get(R.string.voice_listening)) }
                startContinuousSession(cause)
            } else {
                runCatching { hideListeningOverlay() }
            }
        }
    }

    /** Continuous PTT-toggled session (Wave B): one long-lived mic capture feeds VAD-segmented
     *  utterances into the shared NLU/agent router (routeUtterance), so a follow-up question from
     *  the agent keeps listening for free — the loop just collects again. Auto-stops after
     *  SILENCE_AUTOSTOP_MS of continuous silence (Wave P: no session cap). */
    private fun startContinuousSession(cause: Long, wake: WakeCall? = null) {
        if (!busy.compareAndSet(false, true)) {
            Trace.event(TraceArea.VOICE, "ptt-ignored", "reason" to "busy", by = cause)
            return
        }
        val traceId = Trace.event(TraceArea.VOICE, "session-start", by = cause)
        sessionTraceId = traceId
        stopReason = null
        ensureSupertonicStressDict()
        // A voice archive that moved on (TtsVoice.archiveRevision) is fetched out-of-band, like
        // the stress dictionary above: the old voice keeps speaking until the new one lands.
        voiceModelDownloads?.updateOutdatedTts()
        voiceModelDownloads?.migrateLegacyAsr()
        // Cancel any preview sample still queued or decoding before barge-in stops TTS.
        runCatching { voiceSamples?.stop() }
        // Barge-in: kill any ongoing TTS so it neither talks over the user nor bleeds into capture.
        runCatching { ttsEngine.stop() }
        lastSpeakingSeenMs = 0L
        pendingWindow = null
        turnLanguage = null
        wakeCall = wake?.also { it.usefulAtMs = clock() }
        processingUtterance = false
        routingJob = null
        cancellableAskJob = null
        stopRequested.set(false)
        _state.value = VoiceUiState.Listening
        pendingOffer = null
        pendingComfort = null
        forgetDialog()
        // Woken by voice the command may already be on its way: a greeting would land on top of it.
        if (wake == null) sayHowCanIHelp()
        if (meaning == null) Log.w(TAG, "no meaning model")
        meaning?.let { reader -> scope.launch(Dispatchers.IO) { runCatching { reader.warmUp() } } }
        // Duck the music the instant the orb appears -- captureSession's own duck fires only after
        // the GigaAM recognizer is constructed (~1.3 s, field defect APK 337). duckMusic() is
        // idempotent (volume already at the duck target returns null), so the inner call becomes
        // a no-op and this early saved volume is the one restored at session teardown.
        // #353: first ask the firmware to duck the stock assistant's way (session coroutine
        // below); once a car is known not to take it, the duck stays right here.
        val askFirmwareDuck = autoVoiceDuck.mayApply()
        val syncDuck = if (askFirmwareDuck) null else runCatching { audioCapture.duckMusic() }.getOrNull()
        // Warm the model and online-voice connections while the driver is still speaking: a cold
        // turn otherwise pays DNS + TLS on both hosts inside the reply latency.
        runCatching { if (gate.ttsEnabled()) ttsEngine.prewarmNetwork() }
        scope.launch { runCatching { agentOrchestrator.prewarm() } }
        val entered = AtomicBoolean(false)
        val launchedJob = scope.launch(start = CoroutineStart.LAZY) {
            entered.set(true)
            val session = coroutineContext[Job]
            var duckLease: AutoVoiceDuck.Lease? = null
            var lastEventMs = System.currentTimeMillis()
            var wasAudible = false   // capture thread only
            var micGated = false     // capture thread only
            val micOpenedAtMs = AtomicLong(0L)
            var clipped = false
            val echoTail = EchoTailMeter() // capture thread only
            // Silence for the auto-stop: the agent's turn does not count (routing here, playback
            // never reaches the recognizer at all), and the countdown starts over once the turn
            // is over, so neither a long thinking phase nor a long answer eats the driver's
            // waiting time after it. Derived from GigaAM's cumulative SilenceTick, which restarts
            // at every SpeechStart.
            var silentMs = 0L
            var lastTickSilentMs = 0L
            var inAgentTurn = false
            // A session that heard speech but never got a phrase out of it is journaled, so the
            // road-noise case ("nothing happened") shows up in the voice history.
            var heardSpeech = false
            var utterances = 0
            var lastForwardedCapturedAtMs: Long? = null
            // Fed below in the recognizer's own collector, so its frames and events stay in order.
            val seats = SeatTracker()
            var shownSeat: SpeakerSeat? = wake?.seat
            try {
                // Bail straight into finally if stopContinuousSession() cancelled this job before
                // it entered, so firmware duck and overlay are not touched on a dead session.
                ensureActive()
                // Before the orb: the duck must not wait for the overlay (bounded by the duck's
                // budget). Applied = STREAM_MUSIC is left alone (its volume is the amp's); otherwise
                // the duck runs the media duck as before and gives it back on deactivate.
                duckLease = if (askFirmwareDuck) {
                    runCatching { autoVoiceDuck.activate(audioCapture::duckMusic, audioCapture::restoreMusic) }
                        .getOrNull()
                } else null
                ensureActive()
                runCatching { showListeningOverlay(appStrings.get(R.string.voice_listening)) }
                wake?.seat?.let { runCatching { moveOverlayHook(it) } }
                // Wave P: no session cap; silence auto-stop below is the only auto-exit.
                // The mark runs on the capture thread when the frame is read, not when it is
                // processed: frames pile up in the capture channel while GigaAM decodes, and a
                // frame the agent's voice was captured in must stay gated however late it comes.
                val pcm = audioCapture.captureSession(maxMs = Long.MAX_VALUE) { samples ->
                    // Read the real, physical playback signal each frame (see
                    // lastSpeakingSeenMs above for why not a collect()-based watcher):
                    // audible(), not the logical speaking flag, which is deliberately held
                    // true across a whole streamed reply (including silent tool rounds) so
                    // this gate would otherwise deafen the mic while the agent "thinks".
                    val audible = ttsEngine.audible()
                    val now = clock()
                    if (audible) {
                        lastSpeakingSeenMs = now
                        promptWaiting = false
                    }
                    else if (wasAudible) {
                        // Transition from audible to silent: notify echo filter
                        echoFilter.onPlaybackEnd()
                    }
                    if (audible != wasAudible) Trace.event(TraceArea.VOICE, if (audible) "tts-start" else "tts-end")
                    wasAudible = audible
                    val gated = inPlaybackWindow(now, lastSpeakingSeenMs + TTS_ECHO_GRACE_MS, audible)
                    if (gated != micGated) {
                        micGated = gated
                        if (!gated) micOpenedAtMs.set(now)
                        Log.i(TAG, if (gated) "mic gated: playback" else "mic open: playback ended +${now - lastSpeakingSeenMs}ms")
                        if (gated) Trace.event(TraceArea.VOICE, "mic-gated")
                        else Trace.event(TraceArea.VOICE, "mic-open", "after_ms" to now - lastSpeakingSeenMs)
                    }
                    echoTail.onFrame(now, audible, samples)?.let {
                        Log.i(TAG, it)
                        Trace.event(TraceArea.VOICE, "echo-tail", "result" to it.removePrefix("echo tail: "))
                    }
                    FrameMark(gated, now)
                }
                    .filter { frame ->
                        // Once a stop has been requested (see stopContinuousSession()) no further
                        // frames are forwarded to the recognizer, even while an in-flight utterance
                        // started before the stop is still being routed.
                        if (stopRequested.get()) return@filter false
                        !frame.mark.gated
                    }
                    .map { frame ->
                        lastForwardedCapturedAtMs = frame.mark.capturedAtMs
                        seats.onFrame(frame.seats)
                        seats.current()?.takeIf { it != shownSeat && !processingUtterance }?.let {
                            shownSeat = it
                            runCatching { moveOverlayHook(it) }
                        }
                        frame.pcm
                    }
                continuousAsr.transcribe(pcm).collect { ev ->
                    when (ev) {
                        is ContinuousAsrEvent.SpeechStart -> {
                            seats.onSpeechStart()
                            hushPrompt()
                            clipped = clock() - micOpenedAtMs.get() < CLIPPED_START_MS
                            heardSpeech = true
                            lastEventMs = System.currentTimeMillis()
                            lastTickSilentMs = 0L
                            // On non-offline languages TinyASR's internal VAD filters cabin noise
                            // to empty text; only a non-empty Utterance resets their 30s silence
                            // auto-stop timer so road noise cannot hold the mic open indefinitely.
                            // Arabic has an offline table but runs on TinyASR too, so it follows the same rule.
                            val language = agentIdentity().language
                            if (language.offline && language != VoiceLanguage.AR) silentMs = 0L
                            // The live VAD now detects speech while a routing child is in
                            // flight; clobbering Thinking here would violate the busy-drop
                            // contract (no state change while an utterance is being routed).
                            if (!processingUtterance) _state.value = VoiceUiState.Listening
                        }
                        is ContinuousAsrEvent.SilenceTick -> {
                            lastEventMs = System.currentTimeMillis()
                            val tickMs = if (ev.silentMs >= lastTickSilentMs) ev.silentMs - lastTickSilentMs else ev.silentMs
                            lastTickSilentMs = ev.silentMs
                            // Never auto-stop while the agent is still working on the answer.
                            val agentTurn = processingUtterance
                            if (agentTurn) {
                                inAgentTurn = true
                            } else {
                                if (inAgentTurn) {
                                    inAgentTurn = false
                                    silentMs = 0L
                                    Log.i(TAG, "Silence auto-stop countdown restarted: the agent's turn is over")
                                }
                                silentMs += tickMs
                            }
                            if (silentMs >= SILENCE_AUTOSTOP_MS && !agentTurn) throw StopSession
                            if (wake != null && !agentTurn && wakeIsOver(wake)) throw StopSession
                        }
                        is ContinuousAsrEvent.Utterance -> {
                            utterances++
                            val verdict = seats.onUtterance()
                            if (seatAware()) {
                                Log.i(TAG, "speaker: ${verdict.log}")
                                Trace.event(TraceArea.VOICE, "speaker", "seat" to (verdict.seat ?: "unsure"), by = traceId)
                            }
                            if (ev.text.isNotBlank()) silentMs = 0L
                            val decodeMs = System.currentTimeMillis() - lastEventMs
                            if (processingUtterance) {
                                Log.i(TAG, busyDropLine(ev.text))
                                Trace.event(TraceArea.VOICE, "dropped", "reason" to "busy", by = turn.heardId)
                                droppedWhileBusy++
                                earcon.busy()
                                return@collect
                            }
                            val capturedAtMs = lastForwardedCapturedAtMs
                            processingUtterance = true
                            speechStartsAtPhrase = speechStarts
                            val job = launch(start = CoroutineStart.LAZY) {
                                runCatching { updateListeningOverlay(appStrings.get(R.string.voice_thinking)) }
                                try {
                                    routeUtterance(Phrase(ev.text, decodeMs, capturedAtMs, verdict.seat, ev.other, clipped))
                                } catch (t: Throwable) {
                                    // A single utterance's routing crashed. Only capture/ASR failures
                                    // (caught below) tear the session down -- this one just gets
                                    // journaled as an error, and the session keeps listening.
                                    if (t is CancellationException) throw t
                                    earcon.fail()
                                    _state.value = VoiceUiState.NotUnderstood(ev.text)
                                    record(VoiceJournalEntry(transcript = ev.text, route = VoiceJournalEntry.Route.REFUSED,
                                        detail = withDecodeMs(ev.text, decodeMs), outcome = VoiceJournalEntry.Outcome.ERROR,
                                        reason = t.message, refusal = VoiceRefusal.INTERNAL_ERROR, asrMs = decodeMs),
                                        "Continuous session utterance failed: decodeMs=$decodeMs ${t.message}")
                                    val lang = agentIdentity().language
                                    val reason = t.message?.let { VoiceOverlayText.localizeKnownError(lang, it) }
                                        ?: VoiceOverlayText.internalError(lang)
                                    announce(VoiceOverlayText.error(lang, reason), "Ошибка")
                                } finally {
                                    if (routingJob === coroutineContext[Job]) {
                                        routingJob = null
                                        processingUtterance = false
                                        runCatching { updateListeningOverlay(appStrings.get(R.string.voice_listening)) }
                                    }
                                    if (stopRequested.get()) session?.cancel()
                                }
                            }
                            routingJob = job
                            job.start()
                            lastEventMs = System.currentTimeMillis()
                        }
                    }
                }
            } catch (e: StopSession) {
                // Expected silence auto-stop. Deferred PTT-stop after an in-flight utterance uses
                // session cancellation from the routing child so the session finally still runs.
                stopReason = "silence"
            } catch (t: Throwable) {
                // A real coroutine cancellation (e.g. stopContinuousSession() cancelling sessionJob
                // while idle) must propagate. Anything else is a genuine capture/ASR failure (e.g.
                // GigaAM's transcribe() throwing) -- unlike a single utterance's routing crash
                // (caught above, session stays open), this tears the whole session down.
                if (t is CancellationException) throw t
                stopReason = "error:${t.javaClass.simpleName}"
                Log.w(TAG, "Continuous session failed: ${t.message}")
                record(VoiceJournalEntry(transcript = "", route = VoiceJournalEntry.Route.REFUSED, detail = "",
                    outcome = VoiceJournalEntry.Outcome.ERROR, reason = t.message, refusal = VoiceRefusal.ASR_FAILED),
                    "Continuous session failed: ${t.message}")
                val lang = agentIdentity().language
                val reason = t.message?.let { VoiceOverlayText.localizeKnownError(lang, it) }
                    ?: VoiceOverlayText.internalError(lang)
                announce(VoiceOverlayText.error(lang, reason), "Ошибка")
            } finally {
                routingJob?.cancel()
                routingJob = null
                cancellableAskJob = null
                processingUtterance = false
                runCatching { audioCapture.restoreMusic(syncDuck) }
                duckLease?.let { runCatching { autoVoiceDuck.deactivate(it) } }
                _listening.value = false
                _state.value = VoiceUiState.Idle
                // Distinct off-cue so the driver can tell session start (ok) and stop apart by ear.
                earcon.off()
                runCatching { hideListeningOverlay() }
                sessionJob = null
                // Before busy is released: a new session resets the reason.
                val noDecodedPhrase = utterances == 0
                if (heardSpeech && noDecodedPhrase && stopReason?.startsWith("error") != true) {
                    record(VoiceJournalEntry(transcript = "", route = VoiceJournalEntry.Route.REFUSED, detail = "",
                        outcome = VoiceJournalEntry.Outcome.NOT_UNDERSTOOD,
                        reason = "речь не выделена из шума", refusal = VoiceRefusal.NO_SEGMENT),
                        "Continuous session heard speech but no phrase: stop=${stopReason ?: "cancel"}")
                }
                Trace.event(TraceArea.VOICE, "session-stop", "reason" to (stopReason ?: "cancel"), by = traceId)
                busy.set(false)
            }
        }
        launchedJob.invokeOnCompletion {
            // Cancelled before the coroutine body ever ran on its dispatcher: run the minimal
            // teardown so _listening, overlay, syncDuck, and busy never stay wedged.
            if (!entered.get()) {
                runCatching { audioCapture.restoreMusic(syncDuck) }
                _listening.value = false
                _state.value = VoiceUiState.Idle
                earcon.off()
                runCatching { hideListeningOverlay() }
                if (sessionJob === launchedJob) sessionJob = null
                Trace.event(TraceArea.VOICE, "session-stop", "reason" to (stopReason ?: "cancel"), by = traceId)
                busy.set(false)
            }
        }
        sessionJob = launchedJob
        _listening.value = true
        launchedJob.start()
    }

    /** Manual PTT barge-in: cuts audible TTS and any still-streaming agent turn without tearing
     *  down the continuous listening session, then cues the driver that the mic is open. */
    private fun bargeInPlayback(cause: Long) {
        Trace.event(TraceArea.VOICE, "barge-in", "by" to "ptt", by = cause)
        runCatching { ttsEngine.stop() }
        lastSpeakingSeenMs = 0L
        pendingClose?.takeIf { it.job.isActive }?.job?.cancel()
        cancellableAskJob?.cancel()
        routingJob?.cancel()
        routingJob = null
        processingUtterance = false
        _state.value = VoiceUiState.Listening
        earcon.start()
        runCatching { updateListeningOverlay(appStrings.get(R.string.voice_listening)) }
    }

    /** User contract: orb button is a hard OFF switch. Cancels everything immediately, regardless
     *  of whether an utterance is mid-routing. Order: (1) set stop flag FIRST so every
     *  continuation path (pcm filter, routing finally, ask callback) sees it before any job is
     *  cancelled; (2) stop TTS; (3) cancel ask job; (4) cancel routing job; (5) cancel session.
     *
     *  Vehicle-write safety: a single binder.transact() is a blocking native call that completes
     *  even when the coroutine is cancelled mid-call, but compound commands (seat switch→level,
     *  fridge mode→temp, composite sequences) issue several writes. VehicleApiImpl wraps one
     *  command's write unit in withContext(NonCancellable), so a started sequence always runs to
     *  completion and cancellation lands between commands; dispatch wrappers rethrow
     *  CancellationException so a cancelled turn is never announced as a failure. */
    private fun stopContinuousSession(reason: String) {
        stopReason = reason
        stopRequested.set(true)   // (1) gate every continuation before cancelling anything
        runCatching { ttsEngine.stop() }
        // The half-streamed answer would otherwise flash again when the next session opens.
        runCatching { clearDialogHook() }
        Log.i(TAG, "stopContinuousSession: hard stop; askActive=${cancellableAskJob?.isActive} routingActive=${routingJob?.isActive}")
        cancellableAskJob?.cancel()  // (2) cancel pending agent ask / follow-up
        routingJob?.cancel()         // (3) cancel in-flight routing (NLU dispatch or agent path)
        sessionJob?.cancel()         // (4) full teardown; routing finally also cancels session
                                     //     via stopRequested, but we do it here too so idle-
                                     //     session stops are instant and not deferred to finally
    }

    private fun journalAskHardStop(transcript: String, decodeMs: Long) {
        record(VoiceJournalEntry(transcript = transcript, route = VoiceJournalEntry.Route.AGENT,
            detail = withDecodeMs(transcript, decodeMs), outcome = VoiceJournalEntry.Outcome.ERROR,
            refusal = VoiceRefusal.HARD_STOP, asrMs = decodeMs), "Agent ask cancelled: hard stop")
    }

    /** Routes one continuous-session utterance through the exact same NLU-resolve -> apply /
     *  agentFallback path the legacy final-transcript routing uses below (VoiceJournal writes,
     *  noteAction, announce — all unchanged). decodeMs is also logged for RTF measurement on
     *  the car, and threaded into the VoiceJournal detail for each utterance. */
    @Suppress("CyclomaticComplexMethod")
    private suspend fun routeUtterance(phrase: Phrase) {
        val decodeMs = phrase.decodeMs
        val capturedAtMs = phrase.capturedAtMs
        turnLanguage = null
        var transcript = phrase.text
        // Recognized as the other language outright: read it again with that language's model.
        val foreign = phrase.other != null && SecondLanguage.isForeign(transcript, agentIdentity().language)
        if (foreign) inOtherLanguage(phrase)?.let { transcript = it }
        // Orb dialog: show "Ты: <phrase>" (clearing any prior answer) and cancel a pending clear so a
        // fresh turn keeps the block visible. The pill has already flipped to "Думаю" at the call site.
        turn = Turn(startedAtMs = System.currentTimeMillis())
        val wake = wakeCall
        val afterCall = if (wakeOn()) WakePhrase.after(transcript) else null
        if (afterCall != null) wake?.confirmed = true
        // Talk in the car after a wake-up or a false alarm: shown and answered only once it turns out
        // to be for us.
        fun forUs(again: String? = null) = wake == null || afterCall != null || wake.confirmed &&
            (wake.misses == 0 || isSecondTry(wake, listOfNotNull(transcript, again)))
        val command = afterCall ?: AgentNameMatcher.stripLeadingName(transcript, agentIdentity().name)
        val seat = phrase.seat ?: wake?.seat?.takeIf { wake.called }
        cancelScheduledClear()
        Log.i(TAG, "Continuous session utterance: decodeMs=$decodeMs")

        // Echo filter: skip when the transcript had a leading agent name (stripLeadingName returned
        // a shorter command), since a driver addressing the agent by name is not self-echo.
        // A silent drop: no earcon, no state change, no spoken "Не понял" -- speaking that phrase
        // would itself be noteSpoken'd and risk being echo-caught again, looping the agent's own voice.
        // The age is taken here, at the check: a late start of this turn must not age the phrase.
        val captureAgeMs = capturedAtMs?.let { (clock() - it).coerceAtLeast(0L) } ?: 0L
        // Before the echo check: a yes repeats words of our own question.
        val offer = takeOffer()?.also { if (answeredOffer(it, command, phrase)) return wasUseful() }
        val comfort = takeComfort()?.also { if (answeredComfort(it, command, phrase)) return wasUseful() }
        val ownCommand = offer != null && isOwnCommand(offer, command, seat)
        if (transcript == command && !ownCommand && echoFilter.isEcho(transcript, captureAgeMs)) {
            // Our own question heard back is no answer to it.
            heard(decodeMs, "echo").also { pendingOffer = offer; pendingComfort = comfort }
            record(VoiceJournalEntry(transcript = transcript, route = VoiceJournalEntry.Route.REFUSED,
                detail = withDecodeMs(transcript, decodeMs), outcome = VoiceJournalEntry.Outcome.NOT_UNDERSTOOD,
                reason = "Эхо своей речи", refusal = VoiceRefusal.ECHO, asrMs = decodeMs),
                "Echo filtered: transcript=\"$transcript\"")
            return
        }
        // The driver goes on talking: a pending close stays off. After the echo check, or our own
        // voice heard back would cancel it; the play_music close is left as it always was.
        pendingClose?.takeIf { it.job.isActive && it.reason != REASON_PLAY_MUSIC }?.let {
            it.job.cancel()
            Log.i(TAG, "${it.reason} auto-close cancelled by a new phrase")
        }

        if (command.isBlank() && afterCall != null) return onlyCalled(transcript, decodeMs)
        if (answeredWhichWindow(command, decodeMs, seat)) return wasUseful()

        // An unanswered clarifying question from the agent outranks every local resolver: the
        // phrase is the ANSWER ("водителя", "закрой все окна" to "что выполнять?") and must reach
        // ask() verbatim. A question the agent asked after acting is not a clarification, see
        // AgentOrchestrator.expectsFollowUp.
        val followUp = runCatching { agentOrchestrator.expectsFollowUp() }.getOrDefault(false)
        val read = if (followUp) Reading(command, Resolution.None(VoiceRefusal.AGENT_FOLLOWUP_WINDOW))
            else read(command, seat, phrase.other.takeUnless { foreign }, wake != null && wake.called && afterCall == null)
                .let { if (it.res is Resolution.None && forUs(it.again)) mended(it, seat, wake == null || afterCall != null || wake.called) ?: it else it }
        val res = read.res
        // Opening the map over the screen, or asking back, is only for somebody who asked us.
        if ((res is Resolution.Route || res is Resolution.Feels) && !forUs()) return notForUs(null, decodeMs)
        if ((res is Resolution.None || res is Resolution.Chat) && !followUp) {
            if (read.text.isBlank()) return onlyCalled(transcript, decodeMs)
            if (res is Resolution.None && wake?.takesAsCall(command) == true) return onlyCalled(transcript, decodeMs)
            // "How are you" is answered in any session, "thank you" may be meant for a passenger.
            val forUsNow = forUs(read.again) || res is Resolution.Chat && (wake?.confirmed == true || !SmallTalk.ends(res.id))
            if (!forUsNow || res is Resolution.None && read.isNoise()) return notForUs(transcript.takeIf { wake?.called == true }, decodeMs)
        }
        if (res is Resolution.None && !followUp && settledWithoutRules(read, command, phrase, seat)) return
        // The sentence acted on, never the raw words it was made of.
        showHeardHook(read.text)
        wasUseful(understood = res !is Resolution.None)
        if (res is Resolution.None) wake?.missed(listOfNotNull(command, read.again), clock())
        heard(decodeMs, res.route, (res as? Resolution.None)?.reason)
        _state.value = VoiceUiState.Thinking
        if (res is Resolution.None) {
            turn = turn.copy(agentReason = res.reason, seat = seat)
            agentFallback(command, decodeMs)
        } else {
            turn = turn.copy(seat = seat)
            apply(res, read.text, decodeMs)
        }
    }

    /** [again]: how the other language's recognizer wrote a phrase neither could place. */
    private class Reading(val text: String, val res: Resolution, val again: String? = null) {
        fun isNoise() = MeaningText.isNoise(text) && (again == null || MeaningText.isNoise(again))
    }

    private fun isSecondTry(wake: WakeCall, readings: List<String>): Boolean {
        val language = agentIdentity().language
        return readings.any { text ->
            wake.again.isOne(text, clock()) { said ->
                NluParser.startsLikeCommand(said, language) || language.pair()?.let { NluParser.startsLikeCommand(said, it) } == true
            }
        }
    }

    /** [read] with words that only sound like a command put right, or the command inside a longer sentence
     *  when it was said [toUs]; null when there is none. */
    private fun mended(read: Reading, seat: SpeakerSeat?, toUs: Boolean): Reading? {
        val own = agentIdentity().language
        val readings = listOfNotNull(read.text to own, read.again?.let { again -> own.pair()?.let { again to it } })
        if (readings.any { MeaningText.forbids(MeaningText.normalize(it.first)) }) return null
        readings.firstNotNullOfOrNull { (text, language) ->
            turnLanguage = language.takeIf { it != own }
            corrected(text, language, seat) ?: if (toUs) inside(text, language, seat) else null
        }?.let { return it }
        turnLanguage = null
        if (own == VoiceLanguage.EN) readings.firstNotNullOfOrNull { inEnglish(it.first, seat) }?.let { return it }
        Log.i(TAG, "not placed: ${readings.joinToString(" / ") { "\"${it.first}\"" }}")
        return null
    }

    /** What the offline tables make of [said], names and "it" included, without routes and rules. */
    private fun understood(said: String, seat: SpeakerSeat?): Resolution {
        val named = resolveNamed(said, seat)
        return if (named is Resolution.None) resolveThatOne(said, seat) ?: named else named
    }

    private fun inEnglish(text: String, seat: SpeakerSeat?): Reading? {
        val words = NluParser.vocabulary(VoiceLanguage.EN)
        val sentence = Misheard.englishInArabic(text, words) { said -> understood(said, seat).takeIf { it !is Resolution.None } } ?: return null
        return guessed(text, sentence, seat)
    }

    private fun corrected(text: String, language: VoiceLanguage, seat: SpeakerSeat?): Reading? {
        val sentence = Misheard.correct(text, language, NluParser.vocabulary(language)) { said ->
            understood(said, seat).takeIf { it !is Resolution.None }
        } ?: return null
        return guessed(text, sentence, seat)
    }

    private fun guessed(text: String, sentence: String, seat: SpeakerSeat?): Reading {
        val res = understood(sentence, seat)
        Log.i(TAG, "put right: \"$text\" -> \"$sentence\"")
        val harmful = res is Resolution.Cmd && CommandSentence.mustAsk(res.commands.map { VoiceCommandLabels.of(it) })
        return Reading(sentence, if (harmful) Resolution.DidYouSay(sentence) else res)
    }

    /** "It's stuffy, open my window for a bit": the command in it. */
    private fun inside(text: String, language: VoiceLanguage, seat: SpeakerSeat?): Reading? {
        val sentence = CommandInside.find(text, language) { placed(it, language, seat) !is Resolution.None } ?: return null
        Log.i(TAG, "inside a sentence: \"$text\" -> \"$sentence\"")
        val res = placed(sentence, language, seat)
        val harmful = res is Resolution.Cmd && CommandSentence.mustAskInside(res.commands.map { VoiceCommandLabels.of(it) })
        return Reading(sentence, if (harmful) Resolution.DidYouSay(sentence) else res)
    }

    /** Some words of a sentence as a command: it opens with a verb, or tells us of heat, cold or fog. */
    private fun placed(words: String, language: VoiceLanguage, seat: SpeakerSeat?): Resolution {
        Comfort.feeling(words)?.let { return Resolution.Feels(it) }
        val res = understood(words, seat)
        val starts = NluParser.startsLikeCommand(words, language)
        val fog = res is Resolution.Cmd && res.commands == listOf(FOG_COMMAND)
        return when {
            res !is Resolution.None && (starts || fog) -> res
            starts -> route(words) ?: Resolution.None(VoiceRefusal.UNRECOGNIZED)
            else -> Resolution.None(VoiceRefusal.UNRECOGNIZED)
        }
    }

    private enum class Meant { DONE, NOT_FOR_US, NOTHING }

    /** No rule knows the phrase: the meaning model may, or it is talk, or only the end of a phrase. */
    private suspend fun settledWithoutRules(read: Reading, command: String, phrase: Phrase, seat: SpeakerSeat?): Boolean {
        val forbidden = listOfNotNull(read.text, read.again).firstOrNull(MeaningText::forbidsCarAction)
        if (forbidden != null) return leftAlone(forbidden, phrase.decodeMs)
        val meant = byMeaning(read, seat, phrase.decodeMs)
        val fragment = phrase.clipped && command.split(' ').size <= CLIPPED_MAX_WORDS
        when {
            meant == Meant.DONE -> Unit
            meant == Meant.NOT_FOR_US && wakeCall?.called == false -> notForUs(null, phrase.decodeMs)
            fragment -> onlyFragment(phrase.text, phrase.decodeMs)
            else -> return false
        }
        return true
    }

    /** "Cool it down" after "Should I cool it down?" is a command, and no echo of the whole question.
     *  Never for the trunk or the locks: there a stray echo would do harm, and a yes is enough. */
    private suspend fun isOwnCommand(offer: PendingOffer, command: String, seat: SpeakerSeat?): Boolean =
        offer.sentence == null && !Meaning.alwaysAsks(offer.label) && MeaningText.normalize(offer.question) != MeaningText.normalize(command) &&
            resolve(command, seat) is Resolution.Cmd

    /** The meaning model's turn, after every rule gave up. It only picks from ordinary commands, which
     *  then pass the same checks as spoken ones. */
    private suspend fun byMeaning(read: Reading, seat: SpeakerSeat?, decodeMs: Long): Meant {
        val reader = meaning ?: return Meant.NOTHING
        val readings = listOfNotNull(read.text, read.again).distinct().mapNotNull { text -> reader.read(text)?.let { text to it } }
        // With the internet agent on, only a sure command goes ahead of it.
        val agentOn = agentOrchestrator.mayAnswer()
        val said = readings.maxByOrNull { it.second.sure }?.first ?: return Meant.NOTHING
        if (said != read.text) turnLanguage = agentIdentity().language.pair()
        return when (val plan = Meaning.plan(readings)) {
            is MeaningPlan.Act -> doMeant(plan.label, seat, said, decodeMs)
            is MeaningPlan.Ask -> if (agentOn) Meant.NOTHING else offer(plan.label, seat, said, decodeMs)
            MeaningPlan.Chat -> if (agentOn) Meant.NOTHING else needsInternet(said, decodeMs)
            MeaningPlan.NotForUs -> Meant.NOT_FOR_US
            MeaningPlan.Unknown -> Meant.NOTHING
        }.also { if (it != Meant.DONE) turnLanguage = null }
    }

    private suspend fun leftAlone(said: String, decodeMs: Long): Boolean {
        if (said.any { it in 'ء'..'ي' }) turnLanguage = VoiceLanguage.AR
        startMeant(said, decodeMs)
        answer("leave_it", Meaning.leaveIt(agentIdentity().language), said, decodeMs)
        return true
    }

    private suspend fun needsInternet(said: String, decodeMs: Long): Meant {
        startMeant(said, decodeMs)
        answer("chat:no_internet", Meaning.noInternetChat(agentIdentity().language), said, decodeMs)
        return Meant.DONE
    }

    private fun startMeant(said: String, decodeMs: Long) {
        showHeardHook(said)
        wasUseful()
        heard(decodeMs, "meaning")
        _state.value = VoiceUiState.Thinking
    }

    private suspend fun doMeant(label: String, seat: SpeakerSeat?, said: String, decodeMs: Long): Meant {
        // A window of an unknown speaker: ask first, it may not be the driver.
        if (seat == null && seatAware() && label.startsWith("window_")) return offer(label, null, said, decodeMs)
        val commands = MeaningCommands.of(label, seat ?: SpeakerSeat.DRIVER, gate.vehicleSnapshot()) ?: return Meant.NOTHING
        val sentence = CommandSentence.of(label, agentIdentity().language) ?: said
        Log.i(TAG, "meant $label: \"$said\"")
        startMeant(sentence, decodeMs)
        turn = turn.copy(seat = seat)
        execute(commands, sentence, decodeMs)
        return Meant.DONE
    }

    private suspend fun offer(label: String, seat: SpeakerSeat?, said: String, decodeMs: Long): Meant {
        val language = agentIdentity().language
        val place = seat ?: SpeakerSeat.DRIVER
        val question = Meaning.question(label, language) ?: return Meant.NOTHING
        // Never offer what could not be done.
        MeaningCommands.of(label, place, gate.vehicleSnapshot()) ?: return Meant.NOTHING
        startMeant(said, decodeMs)
        record(nluEntry(said, decodeMs, "offer:$label", VoiceJournalEntry.Outcome.OK).copy(answer = question),
            "Offered: $label")
        _state.value = VoiceUiState.AgentAnswer(question)
        pendingOffer = PendingOffer(label, place, question, clock() + OFFER_MS)
        announce(question, question)
        return Meant.DONE
    }

    /** A sentence we had to guess at, and one that must not be guessed wrong. */
    private suspend fun askDidYouSay(sentence: String, decodeMs: Long) {
        val language = agentIdentity().language
        val question = CommandSentence.didYouSay(sentence, language)
        record(nluEntry(sentence, decodeMs, "ask:did_you_say", VoiceJournalEntry.Outcome.OK).copy(answer = question), "Asked: $question")
        _state.value = VoiceUiState.AgentAnswer(question)
        pendingOffer = PendingOffer("did_you_say", turn.seat ?: SpeakerSeat.DRIVER, question, clock() + OFFER_MS, sentence, turnLanguage)
        announce(question, question)
    }

    private fun takeOffer(): PendingOffer? = pendingOffer?.also { pendingOffer = null }?.takeIf { clock() <= it.untilMs }

    private fun takeComfort(): PendingComfort? =
        pendingComfort?.also { pendingComfort = null }?.takeIf { clock() <= it.untilMs }

    private suspend fun askComfort(feeling: Comfort.Feeling, transcript: String, decodeMs: Long) =
        askNext(PendingComfort(feeling, turn.seat ?: SpeakerSeat.DRIVER, turnLanguage, seatNext = false, untilMs = 0L),
            Comfort.askTemperature(agentIdentity().language), transcript, decodeMs)

    private suspend fun askNext(next: PendingComfort, question: String, transcript: String, decodeMs: Long) {
        earcon.ok()
        record(nluEntry(transcript, decodeMs, if (next.seatNext) "ask:seat" else "ask:temperature", VoiceJournalEntry.Outcome.OK)
            .copy(answer = question), "Asked: $question")
        _state.value = VoiceUiState.AgentAnswer(question)
        pendingComfort = next.copy(untilMs = clock() + COMFORT_MS)
        announce(question, question)
    }

    /** True when the phrase answered our question about the temperature or the seat. */
    private suspend fun answeredComfort(asked: PendingComfort, command: String, phrase: Phrase): Boolean {
        val other = phrase.other?.let { runCatching(it).getOrNull() }
        val reply = listOfNotNull(command, other).firstNotNullOfOrNull { Comfort.read(it, asked.feeling, asked.seatNext) } ?: return false
        heard(phrase.decodeMs, "comfort")
        showHeardHook(phrase.text)
        turn = turn.copy(seat = asked.seat)
        turnLanguage = asked.language
        _state.value = VoiceUiState.Thinking
        when (reply) {
            is Comfort.Reply.Seat -> doSeat(reply.answer, asked, phrase)
            is Comfort.Reply.Degrees -> doTemperature(reply.degrees, asked, phrase)
            Comfort.Reply.Unclear -> askNext(asked, Comfort.askAgain(agentIdentity().language), phrase.text, phrase.decodeMs)
            Comfort.Reply.NoTemperature -> askSeatOrLeave(asked, phrase)
        }
        return true
    }

    private suspend fun doTemperature(degrees: Int, asked: PendingComfort, phrase: Phrase) {
        val language = agentIdentity().language
        val commands = Comfort.temperatureCommands(degrees, acOn = gate.vehicleSnapshot()?.acStatus == 1)
        val question = if (asked.seat.isFront) Comfort.askSeat(asked.feeling, language) else null
        val reply = listOfNotNull(Comfort.degreesSet(degrees, language), question).joinToString(" ")
        val done = execute(commands, phrase.text, phrase.decodeMs, reply = reply)
        if (done && question != null) pendingComfort = asked.copy(seatNext = true, untilMs = clock() + COMFORT_MS)
    }

    private suspend fun doSeat(answer: Comfort.SeatAnswer, asked: PendingComfort, phrase: Phrase) {
        val command = Comfort.seatCommand(answer, asked.seat)
        if (command != null) execute(listOf(command), phrase.text, phrase.decodeMs)
        else answer("comfort:no", Meaning.okay(agentIdentity().language), phrase.text, phrase.decodeMs)
    }

    /** No temperature wanted: the seat may still be. */
    private suspend fun askSeatOrLeave(asked: PendingComfort, phrase: Phrase) {
        val language = agentIdentity().language
        if (asked.seat.isFront) askNext(asked.copy(seatNext = true), Comfort.askSeat(asked.feeling, language), phrase.text, phrase.decodeMs)
        else answer("comfort:no", Meaning.okay(language), phrase.text, phrase.decodeMs)
    }

    /** True when [command], or what the other recognizer made of it, was a yes or a no. */
    private suspend fun answeredOffer(offer: PendingOffer, command: String, phrase: Phrase): Boolean {
        val yes = YesNo.read(command)
            ?: phrase.other?.let { runCatching(it).getOrNull() }?.let(YesNo::read) ?: return false
        heard(phrase.decodeMs, "offer")
        showHeardHook(phrase.text)
        if (offer.sentence != null && yes) {
            turn = turn.copy(seat = offer.seat)
            _state.value = VoiceUiState.Thinking
            showHeardHook(offer.sentence)
            turnLanguage = offer.language
            apply(understood(offer.sentence, offer.seat), offer.sentence, phrase.decodeMs)
            return true
        }
        val language = agentIdentity().language
        val commands = MeaningCommands.of(offer.label, offer.seat, gate.vehicleSnapshot())
        turn = turn.copy(seat = offer.seat)
        _state.value = VoiceUiState.Thinking
        when {
            !yes -> answer("offer:no", Meaning.okay(language), phrase.text, phrase.decodeMs)
            commands != null -> execute(commands, phrase.text, phrase.decodeMs)
            else -> agentFallback(command, phrase.decodeMs)
        }
        return true
    }

    /** [command] in the configured language, then without a garbled wake phrase in front of it, then
     *  as the other language's model heard it. A miss everywhere leaves the first reading. */
    private suspend fun read(command: String, seat: SpeakerSeat?, other: (() -> String)?, garbledCall: Boolean): Reading {
        val plain = Reading(command, resolve(command, seat))
        if (plain.res !is Resolution.None) return plain
        if (garbledCall) {
            for (ending in WakePhrase.endings(command)) {
                val res = resolve(ending, seat)
                if (res is Resolution.Cmd) return Reading(ending, res)
            }
        }
        val again = other?.let { inOtherLanguage(it) } ?: return plain
        val afterCall = if (wakeOn()) WakePhrase.after(again) else null
        if (afterCall != null) wakeCall?.confirmed = true
        if (afterCall?.isBlank() == true) return Reading("", plain.res)
        val text = afterCall ?: again
        val res = resolve(text, seat)
        if (res !is Resolution.None) return Reading(text, res)
        turnLanguage = null
        return Reading(command, plain.res, text)
    }

    private fun inOtherLanguage(phrase: Phrase): String? = phrase.other?.let(::inOtherLanguage)

    /** The other model's text, with the turn switched to its language, or null when it heard nothing. */
    private fun inOtherLanguage(other: () -> String): String? {
        val pair = agentIdentity().language.pair() ?: return null
        val text = runCatching(other).getOrDefault("").takeIf { it.isNotBlank() } ?: return null
        turnLanguage = pair
        Log.i(TAG, "read again as ${pair.code}")
        return text
    }

    private fun wakeOn(): Boolean = runCatching { gate.wakeWord() }.getOrDefault(false)

    private fun wakeIsOver(wake: WakeCall): Boolean =
        clock() - maxOf(wake.usefulAtMs, lastSpeakingSeenMs) >= WAKE_LISTEN_MS

    private fun wasUseful(understood: Boolean = true) {
        wakeCall?.let {
            it.called = false
            // One more miss in a row, or a fresh start.
            if (understood) it.again.understood()
            if (understood) it.misses = 0
            it.usefulAtMs = clock()
        }
    }

    /** "Hey BYD" and a pause: the assistant asks what to do, unless the command is already coming. */
    private suspend fun onlyCalled(transcript: String, decodeMs: Long) {
        forgetDialog()
        heard(decodeMs, "wake-only")
        wakeCall?.let { it.usefulAtMs = clock() }
        _state.value = VoiceUiState.Listening
        Log.i(TAG, "only called: \"$transcript\"")
        if (spokenPrompt()) {
            delay(PROMPT_PAUSE_MS)
            if (speechStarts != speechStartsAtPhrase) return
        }
        sayHowCanIHelp()
    }

    /** "How can I help?" in place of a beep; the beep stays when the voice is off or not ready. */
    private fun sayHowCanIHelp() {
        val text = howCanIHelp(agentIdentity().language)
        val spoken = spokenPrompt() && gate.ttsEnabled() && runCatching { ttsEngine.speak(text) }.getOrDefault(false)
        if (!spoken) return earcon.ok()
        promptWaiting = true
        noteOwnSpeech(text)
    }

    private fun spokenPrompt(): Boolean = runCatching { gate.spokenPrompt() }.getOrDefault(false)

    /** Somebody started talking. A greeting not heard yet would only cover the command. */
    private fun hushPrompt() {
        speechStarts++
        if (promptWaiting && !ttsEngine.audible()) {
            runCatching { ttsEngine.stop() }
            lastSpeakingSeenMs = 0L
        }
        promptWaiting = false
    }

    /** [firstPhrase]: only what woke us goes to the log, never the talk after it. */
    private fun notForUs(firstPhrase: String?, decodeMs: Long) {
        heard(decodeMs, "not-for-us")
        _state.value = VoiceUiState.Listening
        Log.i(TAG, "talk after a wake-up ignored" + firstPhrase?.let { ": \"${AgentTrace.clip(it, LOG_FIELD_CHARS)}\"" }.orEmpty())
    }

    /** The driver spoke over our reply and only the end was recorded: a spoken "didn't get that" would
     *  talk over the next try as well. */
    private fun onlyFragment(transcript: String, decodeMs: Long) {
        heard(decodeMs, "refused", "clipped")
        showHeardHook(transcript)
        earcon.fail()
        _state.value = VoiceUiState.NotUnderstood(transcript)
        record(VoiceJournalEntry(transcript = transcript, route = VoiceJournalEntry.Route.REFUSED,
            detail = withDecodeMs(transcript, decodeMs), outcome = VoiceJournalEntry.Outcome.NOT_UNDERSTOOD,
            refusal = VoiceRefusal.UNRECOGNIZED, asrMs = decodeMs), "Beginning not recorded: transcript=\"$transcript\"")
    }

    /** With the seat option on, the agent is told where the speaker sits when they speak of their place. */
    private fun phraseForAgent(transcript: String): String =
        if (seatAware()) OwnPlace.withSeatNote(transcript, agentIdentity().language, turn.seat) else transcript

    private fun seatAware(): Boolean = runCatching { gate.seatAware() }.getOrDefault(false)

    /** Runs the phrase that waits for "Which window?" when [command] names a seat, or says "mine"
     *  from a seat that is clear now. Anything else drops it and is routed as a phrase of its own. */
    private suspend fun answeredWhichWindow(command: String, decodeMs: Long, heardFrom: SpeakerSeat?): Boolean {
        val pending = pendingWindow ?: return false
        pendingWindow = null
        if (clock() > pending.untilMs) return false
        val language = agentIdentity().language
        val seat = OwnPlace.answer(command, language)
            ?: heardFrom?.takeIf { OwnPlace.isMine(command, language) }
            ?: return false
        val res = parse(pending.phrase, seat)
        if (res is Resolution.None) return false
        heard(decodeMs, res.route)
        showHeardHook(command)
        turn = turn.copy(seat = heardFrom)
        _state.value = VoiceUiState.Thinking
        apply(res, pending.phrase, decodeMs)
        return true
    }

    /** The microphones could not tell who spoke: ask, never guess a window. */
    private suspend fun askWhichWindow(transcript: String, decodeMs: Long, about: String) {
        val (question, hint) = OwnPlace.question(agentIdentity().language)
        earcon.ok()
        _state.value = VoiceUiState.Done(transcript)
        record(nluEntry(transcript, decodeMs, "ask:which_window", VoiceJournalEntry.Outcome.OK).copy(answer = hint),
            "Speaker's seat unclear, asked which window: transcript=\"$transcript\"")
        pendingWindow = PendingWindow(about, clock() + WHICH_WINDOW_MS)
        announce(hint, question)
    }

    /** Trace event of the phrase: where it went (never what was said); the cause of the turn. */
    private fun heard(decodeMs: Long, route: String, why: String? = null) {
        val id = Trace.event(TraceArea.VOICE, "heard", "route" to route, "why" to why, "asr_ms" to decodeMs,
            by = sessionTraceId)
        turn = turn.copy(heardId = id)
    }

    /** Appends the continuous-session decode latency to a journal detail string. */
    private fun withDecodeMs(text: String, decodeMs: Long): String =
        "$text decodeMs=$decodeMs"

    /** Side-effect-free resolution of a transcript to an actionable command. Precedence (the
     *  agent follow-up window, checked by the caller, outranks all of them):
     *  1. an automation phrase equal to the whole utterance, word for word after normalization;
     *  2. the built-in NluParser on the full utterance;
     *  3. the agent (Resolution.None, with the parser's reason).
     *  An automation phrase goes first so the user can take over a phrase the parser gets wrong;
     *  it never fires from inside a longer utterance, so «открой окно» never swallows
     *  «открой окно наполовину», «не открывай окно» or «открой окно на палец». */
    private suspend fun resolve(text: String, seat: SpeakerSeat?): Resolution {
        automationResolver.match(text)?.let { return Resolution.Auto(it) }
        Comfort.feeling(text)?.let { return Resolution.Feels(it) }
        val plain = resolveNamed(text, seat)
        if (plain !is Resolution.None) return plain
        return resolveThatOne(text, seat)
            ?: route(text)
            ?: SmallTalk.reply(text, agentIdentity().language, chatTurn)?.let { Resolution.Chat(it.id, it.text) }
            ?: plain
    }

    private fun route(text: String): Resolution? = when (val place = RouteRequest.of(text, agentIdentity().language)) {
        null -> null
        RouteRequest.HOME, RouteRequest.WORK -> Resolution.Navigate(place, go = true)
        else -> Resolution.Route(place)
    }

    /** "Close it": the last thing this speaker opened or closed, read again as a full command. */
    private fun resolveThatOne(text: String, seat: SpeakerSeat?): Resolution? {
        val language = agentIdentity().language
        return when (val found = recentTargets.find(seat, System.currentTimeMillis())) {
            RecentTargets.Found.Nothing -> null
            RecentTargets.Found.Unclear -> ThatOne.aboutOwnWindow(text, language)
                ?.takeIf { parse(it, SpeakerSeat.DRIVER) is Resolution.Cmd }?.let { Resolution.WhichWindow(it) }
            // Only a command on that very thing: a pronoun in any other sentence stays what it was.
            is RecentTargets.Found.One -> ThatOne.rewrite(text, language, found.target)?.let { parse(it) }
                ?.takeIf { it is Resolution.Cmd && targetOf(it.commands) == found.target }
        }
    }

    private fun targetOf(commands: List<String>): ThatOne.Target? =
        ThatOne.Target.of(commands.map { VoiceCommandLabels.of(it) })

    private fun resolveNamed(text: String, seat: SpeakerSeat?): Resolution {
        if (!seatAware()) return parse(text)
        if (seat == null && OwnPlace.mentionsWindow(text, agentIdentity().language)) {
            // Only when it is a window command at all; otherwise the agent gets it.
            val known = parse(text, SpeakerSeat.DRIVER)
            return if (known is Resolution.Cmd) Resolution.WhichWindow() else known
        }
        return parse(text, seat)
    }

    private fun parse(text: String, seat: SpeakerSeat? = null): Resolution {
        val language = agentIdentity().language
        return when (val o = NluOutcome.of(NluParser.parseFrom(text, language, seat))) {
            is NluOutcome.Refused -> Resolution.None(o.reason)
            is NluOutcome.Understood -> when (val r = o.result) {
                is ParseResult.Command -> Resolution.Cmd(r.commands, VoiceCommandLabels.of(r.commands))
                is ParseResult.RelativeTemp -> Resolution.RelTemp(r.sign)
                is ParseResult.Volume -> Resolution.Vol(r.payload)
                ParseResult.Music -> Resolution.Music
                is ParseResult.Navigate -> Resolution.Navigate(r.shortcut, r.go)
                ParseResult.OpenNavigator -> Resolution.OpenNavigator
                // A value the car does not report goes to the agent, never a made-up answer; so does
                // every question while the snapshot is not live: it is never cleared on transport
                // loss, and the range, kept elsewhere, would be just as old.
                is ParseResult.Ask -> r.question
                    .takeIf { gate.snapshotAgeMs()?.let { it <= ASK_MAX_SNAPSHOT_AGE_MS } == true }
                    ?.answer(gate.vehicleSnapshot(), gate.rangeKm(), language)
                    ?.let { Resolution.Answer(r.question, it) } ?: Resolution.None(VoiceRefusal.VALUE_UNKNOWN)
                ParseResult.Unrecognized -> Resolution.None(VoiceRefusal.UNRECOGNIZED)
            }
        }
    }

    /** Execute a resolved command and set the terminal voice UI state. */
    @Suppress("CyclomaticComplexMethod") // one line per kind of answer
    private suspend fun apply(res: Resolution, transcript: String, decodeMs: Long) {
        when (res) {
            is Resolution.Cmd -> execute(res.commands, transcript, decodeMs, res.label)
            is Resolution.RelTemp -> dispatchRelativeTemp(res.sign, transcript, decodeMs)
            is Resolution.Vol -> dispatchVolume(res.payload, transcript, decodeMs)
            Resolution.Music -> dispatchMusic(transcript, decodeMs)
            is Resolution.Navigate -> dispatchHomeWork(res.shortcut, res.go, transcript, decodeMs)
            Resolution.OpenNavigator -> dispatchOpenNavigator(transcript, decodeMs)
            is Resolution.Route -> dispatchPlace(res.place, transcript, decodeMs)
            is Resolution.DidYouSay -> askDidYouSay(res.sentence, decodeMs)
            is Resolution.Feels -> askComfort(res.feeling, transcript, decodeMs)
            is Resolution.Answer -> answer("ask:${res.question.id}", res.text, transcript, decodeMs)
            is Resolution.Chat -> {
                chatTurn++
                answer("chat:${res.id}", res.text, transcript, decodeMs)
            }
            is Resolution.WhichWindow -> askWhichWindow(transcript, decodeMs, res.about ?: transcript)
            is Resolution.Auto -> fireAutomation(res.match, transcript, decodeMs)
            is Resolution.None -> agentFallback(transcript, decodeMs)
        }
    }

    /** Schedule the voice UI state's fall-back to Idle after a terminal state. Cancels any prior pending
     *  reset; the generation token + busy check guarantee a newer session's state is never
     *  clobbered (a reset only fires if its generation is still current and no session is active). */
    private fun scheduleIdleReset() {
        val gen = resetGen.incrementAndGet()
        resetJob?.cancel()
        resetJob = scope.launch {
            delay(idleResetDelayMs)
            if (resetGen.get() == gen && !busy.get()) {
                _state.value = VoiceUiState.Idle
            }
        }
    }

    /** Arms the orb-dialog clear after a terminal answer: waits out the spoken answer (immediate if
     *  TTS is off/idle, since speaking is already false), then hides the dialog block after a dwell.
     *  Cancels any previously armed clear so only the latest answer's timer runs.
     *
     *  A driver who only hears the answer needs the fixed dwell after it is spoken; a driver who
     *  has to READ it needs time proportional to its length, so an unspoken long answer stays up
     *  until it can be read (bounded by [DIALOG_READ_MAX_MS] — the orb must not sit there forever). */
    private fun scheduleClear(text: String, spoken: Boolean) {
        clearJob?.cancel()
        clearJob = scope.launch {
            ttsEngine.speaking.first { !it }   // wait out the spoken answer (immediate if TTS off)
            delay(readingDwellMs(text, spoken))
            clearDialogHook()
        }
    }

    /** How long the dialog block stays after the answer is on screen. */
    private fun readingDwellMs(text: String, spoken: Boolean): Long =
        if (spoken) dialogClearDelayMs
        else (text.length * DIALOG_READ_MS_PER_CHAR).coerceIn(dialogClearDelayMs, DIALOG_READ_MAX_MS)

    /** Cancels a pending orb-dialog clear so a new utterance keeps the block on screen. */
    /** A new call starts with an empty pop-up, not with the last command and answer. */
    private fun forgetDialog() {
        cancelScheduledClear()
        runCatching { clearDialogHook() }
    }

    private fun cancelScheduledClear() {
        clearJob?.cancel()
    }

    /** Close-after-command toggle: a done command or a final agent answer closes the session once
     *  the reply is heard, or, when nothing was said aloud, once the text had time to be read.
     *  The gate read is guarded: a failed settings read keeps the session open, as before. */
    private fun closeAfterCommand(text: String, spoken: Boolean, reply: TtsEngine.SpeechQueue? = null) {
        if (sessionJob == null || !runCatching { gate.closeAfterCommand() }.getOrDefault(false)) return
        scheduleSessionClose("auto-close", waitForSpeech = spoken, dwellMs = readingDwellMs(text, spoken = false), reply = reply)
    }

    /** Closes the running session after the reply: with [waitForSpeech] once playback began and
     *  ended (the whole [reply] queue when the reply was queued), else after [dwellMs]. [reason]
     *  goes to the session-stop trace. A newer close replaces a pending one. */
    private fun scheduleSessionClose(
        reason: String,
        waitForSpeech: Boolean,
        dwellMs: Long = 0L,
        reply: TtsEngine.SpeechQueue? = null,
    ) {
        val closingJob = sessionJob ?: return
        Log.i(TAG, "$reason auto-close armed: waitForSpeech=$waitForSpeech queued=${reply != null} dwellMs=$dwellMs")
        pendingClose?.job?.cancel()
        val job = scope.launch(start = CoroutineStart.LAZY) {
            if (waitForSpeech) {
                if (reply != null) {
                    // speaking dips false between two queued sentences (online voices report it
                    // per sentence), so the queue itself tells when the last one was handed out.
                    reply.awaitPlayed()
                } else {
                    // speak()/enqueue() returns before the TTS worker flips speaking=true, so
                    // waiting for !speaking alone completes immediately and would cut the reply
                    // before it starts. Wait (bounded) for playback to begin, then for it to
                    // end; if it never begins (TTS off, synth failed), the grace elapses and
                    // the session still closes.
                    withTimeoutOrNull(SPEAK_START_GRACE_MS) { ttsEngine.speaking.first { it } }
                }
                ttsEngine.speaking.first { !it }   // let the agent finish its own reply first
            } else {
                delay(dwellMs)
            }
            ensureActive()   // a cancel that landed right as the wait ended still wins
            // PTT restarting a session stops TTS -- the very signal this coroutine
            // waits for -- so only close the session this reply belongs to, never a
            // newer one the user has already started.
            if (sessionJob === closingJob) stopContinuousSession(reason)
        }
        pendingClose = PendingClose(reason, job)
        job.start()
    }

    private suspend fun execute(
        commands: List<String>,
        transcript: String,
        decodeMs: Long,
        label: String = VoiceCommandLabels.of(commands),
        reply: String? = null,
    ): Boolean {
        val resolvedCommands = (driverMemory?.let { mem ->
            commands.flatMap { cmd -> DriverPreferenceResolver.applyToOfflineCommand(cmd, mem, transcript).split("+") }
        } ?: commands).map { RoofShade.forThisCar(it) }.let { Comfort.withAcOn(it, gate.vehicleSnapshot()) }
        val snapshot = gate.vehicleSnapshot()
        val cmdLog = resolvedCommands.joinToString("+")
        // Fail CLOSED on unknown speed for window- and sunroof-open commands (both speed-gated
        // predicates after the T12 split): ActionDispatcher.safetyBlockReason() returns null
        // (no block) when data == null, so without this guard a voice "открой окна"/"открой люк"
        // at unknown speed would dispatch unchecked. Sunshade needs no speed and is not held.
        // Automations keep the fail-soft data==null semantics untouched.
        if (snapshot == null && resolvedCommands.any {
                ActionDispatcher.isWindowOpenCommand(it) || ActionDispatcher.isSunroofOpenCommand(it)
            }) {
            earcon.fail()
            val reason = ActionDispatcher.BlockReason.SpeedUnknown.toText(context)
            _state.value = VoiceUiState.Blocked(reason)
            record(nluEntry(transcript, decodeMs, label, VoiceJournalEntry.Outcome.BLOCKED)
                .copy(reason = reason, refusal = VoiceRefusal.gate("speed_unknown")), "NLU blocked (speed unknown): cmd=$cmdLog transcript=\"$transcript\"")
            announce(VoiceOverlayText.refused(agentIdentity().language, transcript, reason), "Не получилось")
            return false
        }
        // The live snapshot is passed through so ActionDispatcher's safety gates
        // (>80 km/h window-open block, frunk standstill block) apply to voice
        // commands exactly as they do to automations (voice-agent spec invariant).
        // DispatchResult.reason holds the error string (not .message — real field name is `reason`).
        // Plural seats resolve to several commands: dispatch in order, stop at the first
        // failure so the announce never claims success for a half-done utterance (#98).
        var failReason: String? = null
        for (command in resolvedCommands) {
            val result = actionDispatcher.dispatch(
                ActionDef(command = command, displayName = command, kind = "param"),
                data = snapshot
            )
            if (!result.success) {
                failReason = result.reason ?: transcript
                break
            }
        }
        if (failReason == null) {
            targetOf(resolvedCommands)?.let { recentTargets.remember(turn.seat, it, System.currentTimeMillis()) }
            earcon.ok()
            _state.value = VoiceUiState.Done(transcript)
            record(nluEntry(transcript, decodeMs, label, VoiceJournalEntry.Outcome.OK),
                "NLU dispatched: cmd=$cmdLog transcript=\"$transcript\"")
            if (reply != null) announce(reply, reply)
            else announce(VoiceOverlayText.done(agentIdentity().language, transcript), "Готово", done = true)
            // Fire-and-forget: the note must never make the voice announce path wait on the
            // agent's mutex, which may be held by a concurrent ask().
            scope.launch { runCatching { agentOrchestrator.noteAction(transcript) } }
        } else {
            earcon.fail()
            _state.value = VoiceUiState.Blocked(failReason)
            record(nluEntry(transcript, decodeMs, label, VoiceJournalEntry.Outcome.BLOCKED)
                .copy(reason = failReason, refusal = VoiceRefusal.DISPATCH_FAILED), "NLU blocked: cmd=$cmdLog transcript=\"$transcript\" reason=$failReason")
            announce(VoiceOverlayText.refused(agentIdentity().language, transcript, failReason), "Не получилось")
        }
        return failReason == null
    }

    /** Relative temperature: read the live AC setpoint, step +-1, clamp 16..33,
     *  then dispatch as an absolute set. Fail-soft if the setpoint is unknown. */
    private suspend fun dispatchRelativeTemp(sign: Int, transcript: String, decodeMs: Long) {
        val acTemp = gate.vehicleSnapshot()?.acTemp
        if (acTemp == null) {
            earcon.fail()
            val lang = agentIdentity().language
            val reason = VoiceOverlayText.tempUnknown(lang)
            _state.value = VoiceUiState.Blocked(reason)
            record(nluEntry(transcript, decodeMs, "ac_temp_step=$sign", VoiceJournalEntry.Outcome.BLOCKED)
                .copy(
                    reason = VoiceOverlayText.tempUnknown(VoiceLanguage.RU),
                    refusal = VoiceRefusal.gate("ac_temp_unknown"),
                ), "NLU blocked (acTemp unknown): transcript=\"$transcript\"")
            announce(VoiceOverlayText.refused(lang, transcript, reason), "Не получилось")
            return
        }
        val target = (acTemp + sign).coerceIn(16, 33)
        execute(listOf("设置温度$target"), transcript, decodeMs)
    }

    /** Media volume is not speed-gated (not a window op). Dispatch as a
     *  media_volume action; the dispatcher's AudioManager applies it. */
    private suspend fun dispatchVolume(payload: String, transcript: String, decodeMs: Long) {
        dispatchMedia(ActionDef(command = "media_volume", displayName = transcript, kind = "media_volume", payload = payload),
            "media_volume=$payload", transcript, decodeMs)
    }

    /** Yandex Music's personal mix: the very action the agent's play_music dispatches with no
     *  query, and the same session close after the reply, or the orb would duck the music. */
    private suspend fun dispatchMusic(transcript: String, decodeMs: Long) {
        val action = ActionDef(command = "", displayName = "Музыка", kind = "yandex_music",
            payload = JSONObject().put("mode", "mybeat").toString())
        if (dispatchMedia(action, "yandex_music=mybeat", transcript, decodeMs)) {
            scheduleSessionClose(REASON_PLAY_MUSIC, waitForSpeech = true)
        }
    }

    /** «поехали домой / на работу»: the agent's own Home/Work route ([AgentTools.routeHomeWork]),
     *  the BYDMate Place «Дом» / «Работа» first, then the navigator's saved point, route started. */
    private suspend fun dispatchHomeWork(shortcut: String, go: Boolean, transcript: String, decodeMs: Long) {
        val route = agentTools.routeHomeWork(shortcut, go)
        val name = route.placeName
        val lang = agentIdentity().language
        val failure = route.error?.let { error ->
            Failure(error, when {
                installedNavigator() == null -> VoiceOverlayText.noNavigator(lang)
                route.viaPlace -> VoiceOverlayText.routeFailed(lang)
                route.addressMissing -> VoiceOverlayText.addressNotFound(
                    lang, VoiceOverlayText.homeWorkPlaceName(lang, shortcut) ?: name,
                )
                // The action named its own reason (no accessibility, split restore): say that one.
                else -> null
            })
        }
        val via = if (route.viaPlace) "place" else "navigator"
        val what = "cmd=navigate shortcut=$shortcut go=$go via=$via"
        val note = route.navigatorNote?.takeIf { it.isNotBlank() }
        if (failure == null && note != null) {
            earcon.ok()
            _state.value = VoiceUiState.Done(transcript)
            record(
                nluEntry(transcript, decodeMs, "navigate=$shortcut", VoiceJournalEntry.Outcome.OK).copy(answer = note),
                "NLU dispatched: $what transcript=\"$transcript\" note=\"$note\"",
            )
            val appLang = appStrings.languageTag.substringBefore('-')
            val spoken = if (lang.code.equals(appLang, ignoreCase = true)) note else "Готово"
            announce(note, spoken, done = true)
            scope.launch { runCatching { agentOrchestrator.noteAction(transcript) } }
        } else {
            report("navigate=$shortcut", what, failure, transcript, decodeMs)
        }
    }

    /** "Navigate to City Stars": the driver's own place of that name, else the map app's search for it. */
    private suspend fun dispatchPlace(place: String, transcript: String, decodeMs: Long) {
        val lang = agentIdentity().language
        val route = agentTools.routeToName(place)
        val what = "cmd=navigate place=\"${route.placeName}\" saved=${route.viaPlace}"
        if (route.error != null) {
            val plain = if (installedNavigator() == null) VoiceOverlayText.noNavigator(lang) else VoiceOverlayText.routeFailed(lang)
            return report("navigate=place", what, Failure(route.error, plain), transcript, decodeMs)
        }
        val shown = CommandSentence.routeShown(route.placeName, navigatorLabel(), route.viaPlace, online(), lang)
        showHeardHook(CommandSentence.routeSentence(route.placeName, lang))
        earcon.ok()
        _state.value = VoiceUiState.Done(shown)
        record(nluEntry(transcript, decodeMs, "navigate=place", VoiceJournalEntry.Outcome.OK).copy(answer = shown),
            "NLU dispatched: $what transcript=\"$transcript\"")
        announce(shown, "Готово", done = true)
        scope.launch { runCatching { agentOrchestrator.noteAction(transcript) } }
    }

    private fun navigatorLabel(): String = runCatching {
        val packages = context.packageManager
        packages.getApplicationLabel(packages.getApplicationInfo(requireNotNull(installedNavigator()), 0)).toString()
    }.getOrDefault("Waze")

    private fun online(): Boolean = runCatching {
        context.getSystemService(android.net.ConnectivityManager::class.java)?.activeNetwork != null
    }.getOrDefault(true)

    /** «открой навигатор»: the app chosen for routes, launched like the agent's launch_app does for
     *  «навигатор»: the first of its packages installed here, the Yandex Navigator last. */
    private suspend fun dispatchOpenNavigator(transcript: String, decodeMs: Long) {
        val pkg = installedNavigator()
        if (pkg == null) {
            report("app_launch=navigator", "cmd=app_launch package=none",
                Failure("no navigator package installed", VoiceOverlayText.noNavigator(agentIdentity().language)),
                transcript, decodeMs)
            return
        }
        dispatchMedia(ActionDef(command = "", displayName = "Запуск навигатора", kind = "app_launch",
            payload = JSONObject().put("packageName", pkg).toString()), "app_launch=$pkg", transcript, decodeMs)
    }

    /** The first package of the navigator chosen for routes that has a launcher entry here (the
     *  check app_launch itself makes), or null when none has. */
    private fun installedNavigator(): String? = agentTools.chosenNavigatorPackages()
        .firstOrNull { context.packageManager.getLaunchIntentForPackage(it) != null }

    /** Runs a dictionary media [action] (never speed-gated) and reports it like any command;
     *  [label] is its journal command. True when it ran. */
    private suspend fun dispatchMedia(action: ActionDef, label: String, transcript: String, decodeMs: Long): Boolean {
        val result = actionDispatcher.dispatch(action, data = gate.vehicleSnapshot())
        report(label, "cmd=${action.kind} payload=${action.payload}",
            if (result.success) null else Failure(result.reason ?: transcript), transcript, decodeMs)
        return result.success
    }

    /** Why a dictionary action did not run: [reason] is journaled and logged; [plain], when set,
     *  is shown and said instead of [reason] and «Не получилось». */
    private class Failure(val reason: String, val plain: String? = null)

    /** Reports a dictionary action like any command; [label] is its journal command, [what]
     *  names it in the log line, [failure] is null when it ran. */
    private suspend fun report(label: String, what: String, failure: Failure?, transcript: String, decodeMs: Long) {
        val lang = agentIdentity().language
        if (failure == null) {
            earcon.ok()
            _state.value = VoiceUiState.Done(transcript)
            record(nluEntry(transcript, decodeMs, label, VoiceJournalEntry.Outcome.OK),
                "NLU dispatched: $what transcript=\"$transcript\"")
            announce(VoiceOverlayText.done(lang, transcript), "Готово", done = true)
            scope.launch { runCatching { agentOrchestrator.noteAction(transcript) } }
        } else {
            val shown = failure.plain ?: failure.reason
            earcon.fail()
            _state.value = VoiceUiState.Blocked(shown)
            record(nluEntry(transcript, decodeMs, label, VoiceJournalEntry.Outcome.BLOCKED)
                .copy(reason = failure.reason, refusal = VoiceRefusal.DISPATCH_FAILED),
                "NLU blocked: $what transcript=\"$transcript\" reason=${failure.reason}")
            val spoken = if (lang == VoiceLanguage.RU) {
                failure.plain ?: "Не получилось"
            } else {
                "Не получилось"
            }
            announce(VoiceOverlayText.refused(lang, transcript, shown), spoken)
        }
    }

    /** A dictionary question answered from the car's readings: said and shown like any other
     *  outcome, journaled as a built-in command with the answer, so a log tells it from the agent. */
    private suspend fun answer(label: String, text: String, transcript: String, decodeMs: Long) {
        earcon.ok()
        _state.value = VoiceUiState.Done(transcript)
        record(nluEntry(transcript, decodeMs, label, VoiceJournalEntry.Outcome.OK).copy(answer = text),
            "NLU answered: cmd=$label answer=\"$text\" transcript=\"$transcript\"")
        val ends = SmallTalk.ends(label.removePrefix("chat:"))
        announce(text, text, done = !ends)
        // "Thank you" or "nothing": the assistant goes as soon as its answer was heard.
        if (ends) scheduleSessionClose("goodbye", waitForSpeech = gate.ttsEnabled(), dwellMs = GOODBYE_DWELL_MS)
    }

    private suspend fun fireAutomation(match: VoiceAutomationMatch, transcript: String, decodeMs: Long) {
        val lang = agentIdentity().language
        val ruleId = match.ruleId
        fun entry(outcome: VoiceJournalEntry.Outcome, reason: String? = null, refusal: String? = null) =
            VoiceJournalEntry(transcript = transcript, route = VoiceJournalEntry.Route.AUTOMATION,
                detail = withDecodeMs(transcript, decodeMs), outcome = outcome, reason = reason,
                command = match.ruleName, refusal = refusal, asrMs = decodeMs)
        when (val fired = automationEngine.fireVoiceRule(ruleId, gate.vehicleSnapshot())) {
            VoiceFireResult.Fired -> {
                // Fired means the rule's actions were handed off to the engine's own
                // scope, not that they already finished (they may still contain a delay);
                // say "Выполняю", not "Выполнено".
                earcon.ok(); _state.value = VoiceUiState.Done(transcript)
                record(entry(VoiceJournalEntry.Outcome.OK),
                    "NLU automation fired: ruleId=$ruleId transcript=\"$transcript\"")
                announce(VoiceOverlayText.running(lang, transcript), "Выполняю", done = true)
                scope.launch { runCatching { agentOrchestrator.noteAction(transcript) } }
            }
            VoiceFireResult.Confirming -> {
                earcon.ok(); _state.value = VoiceUiState.Done(transcript)
                record(entry(VoiceJournalEntry.Outcome.OK),
                    "NLU automation confirming: ruleId=$ruleId transcript=\"$transcript\"")
                announce(VoiceOverlayText.done(lang, transcript), "Готово", done = true)
                scope.launch { runCatching { agentOrchestrator.noteAction(transcript) } }
            }
            VoiceFireResult.ParkRequired -> {
                // Same app-locale resolution as BlockReason.toText — the application
                // context follows the head unit's system locale, not the app language (#162).
                val reason = context.appLocalizedContext().getString(R.string.voice_block_park_required)
                earcon.fail(); _state.value = VoiceUiState.Blocked(reason)
                record(entry(VoiceJournalEntry.Outcome.BLOCKED, reason, VoiceRefusal.gate("park_required")),
                    "NLU automation blocked (park required): ruleId=$ruleId transcript=\"$transcript\"")
                announce(VoiceOverlayText.refused(lang, transcript, reason), "Не получилось")
            }
            VoiceFireResult.SpeedUnknown -> {
                val reason = ActionDispatcher.BlockReason.SpeedUnknown.toText(context)
                earcon.fail(); _state.value = VoiceUiState.Blocked(reason)
                record(entry(VoiceJournalEntry.Outcome.BLOCKED, reason, VoiceRefusal.gate("speed_unknown")),
                    "NLU automation blocked (speed unknown): ruleId=$ruleId transcript=\"$transcript\"")
                announce(VoiceOverlayText.refused(lang, transcript, reason), "Не получилось")
            }
            is VoiceFireResult.ConstraintNotMet -> {
                earcon.fail(); _state.value = VoiceUiState.Blocked(fired.reason)
                record(entry(VoiceJournalEntry.Outcome.BLOCKED, fired.reason, VoiceRefusal.gate("constraint_not_met")),
                    "NLU automation blocked (constraint not met): ruleId=$ruleId transcript=\"$transcript\"")
                announce(VoiceOverlayText.refused(lang, transcript, fired.reason), "Не получилось")
            }
            VoiceFireResult.NotFound -> {
                earcon.fail(); _state.value = VoiceUiState.NotUnderstood(transcript)
                record(entry(VoiceJournalEntry.Outcome.NOT_UNDERSTOOD, refusal = VoiceRefusal.RULE_NOT_FOUND),
                    "NLU automation rule not found: ruleId=$ruleId transcript=\"$transcript\"")
                if (transcript.isNotBlank()) {
                    announce(VoiceOverlayText.notUnderstood(lang, transcript), "Не понял")
                }
            }
        }
    }

    /** LLM-agent fallback for FINAL transcripts no local resolver matched. A disabled or
     *  unconfigured-off agent degrades to the pre-agent NotUnderstood behaviour. The agent's
     *  own tools re-check every dispatcher safety gate — nothing here bypasses them. */
    private suspend fun agentFallback(transcript: String, decodeMs: Long) {
        // Why no local resolver took the phrase: the agent entries below carry it.
        val why = turn.agentReason ?: VoiceRefusal.UNRECOGNIZED
        if (transcript.isBlank()) {
            earcon.fail()
            _state.value = VoiceUiState.NotUnderstood(transcript)
            record(VoiceJournalEntry(transcript = transcript, route = VoiceJournalEntry.Route.REFUSED,
                detail = withDecodeMs(transcript, decodeMs), outcome = VoiceJournalEntry.Outcome.NOT_UNDERSTOOD,
                refusal = VoiceRefusal.ASR_EMPTY, asrMs = decodeMs), "Agent skipped: blank transcript")
            announce(VoiceOverlayText.notUnderstoodBlank(agentIdentity().language), "Не понял")
            return
        }
        val queue = if (gate.ttsEnabled()) runCatching { ttsEngine.startQueue() }.getOrNull() else null
        val streamed = StringBuilder()
        var queuedAny = false
        // Whether the filler alone reached the TTS queue. Audible, but not an answer sentence:
        // must not suppress the earcon+legacy-speak fallback below (queuedAny gates that), or the
        // driver hears only the filler when the real answer fails to enqueue. Still counts toward
        // "something was said aloud" for the dialog dwell timer (didSpeak below).
        var fillerQueued = false
        var r: AgentResult? = null
        coroutineScope {
            // LAZY so the body cannot run before askJob is assigned: the callback below gates
            // on askJob.isCancelled — a PER-TURN cancellation mark. The global stopRequested
            // flag alone is not enough: a following session (continuous or legacy) resets it,
            // which would un-mute late callbacks from this already-hard-stopped turn.
            lateinit var askJob: Job
            askJob = launch(Trace.causedBy(turn.heardId), start = CoroutineStart.LAZY) {
                r = agentOrchestrator.ask(
                    phraseForAgent(transcript),
                    // The filler is speech only: queued for TTS, never shown in the orb's answer
                    // row. With TTS off (no queue) there is no filler at all.
                    onFiller = queue?.let { q ->
                        { phrase ->
                            // Same hard stop gate as the sentence callback below.
                            if (!stopRequested.get() && !askJob.isCancelled &&
                                runCatching { q.enqueue(phrase) }.getOrDefault(false)
                            ) {
                                noteOwnSpeech(phrase)
                                fillerQueued = true
                            }
                        }
                    },
                ) { sentence ->
                    // Hard stop gate: the SSE loop can emit one more sentence between the ask
                    // job's cancellation and its next suspension point; this callback is
                    // non-suspend, so it must check for itself (the TTS queue is already
                    // superseded by tts.stop(), but the orb dialog repaint is not).
                    if (stopRequested.get() || askJob.isCancelled) return@ask
                    val spoken = sanitizeForTts(sentence)
                    if (queue != null && spoken.isNotEmpty() && runCatching { queue.enqueue(spoken) }.getOrDefault(false)) {
                        noteOwnSpeech(spoken)
                        queuedAny = true
                    }
                    if (streamed.isNotEmpty()) streamed.append(' ')
                    streamed.append(sentence)
                    showAnswerHook(streamed.toString())
                }
            }
            cancellableAskJob = askJob
            askJob.start()
            try {
                askJob.join()
            } catch (e: CancellationException) {
                // The hard stop cancels this routing turn together with the ask, so join() throws
                // here; the stop itself already dropped the half answer from the dialog.
                if (stopRequested.get()) journalAskHardStop(transcript, decodeMs)
                throw e
            } finally {
                cancellableAskJob = null
            }
        }
        runCatching { queue?.finish() }
        // Null only when the ask was cancelled, which only the hard stop does: when the ask ended
        // before this turn saw its own cancellation, join() returned normally.
        val result = r ?: run {
            if (stopRequested.get()) journalAskHardStop(transcript, decodeMs)
            return
        }
        // Hard stop gate: if the orb went off between ask.join() returning and this point,
        // the answer must not resurrect state, TTS, or the orb dialog (the path below has
        // no suspension point that would deliver the cancellation).
        if (stopRequested.get()) {
            record(VoiceJournalEntry(transcript = transcript, route = VoiceJournalEntry.Route.AGENT,
                detail = withDecodeMs(transcript, decodeMs), outcome = VoiceJournalEntry.Outcome.ERROR,
                refusal = VoiceRefusal.HARD_STOP, asrMs = decodeMs), "Agent answer suppressed: hard stop")
            return
        }
        when (result) {
            is AgentResult.Answer -> {
                // Gated on queuedAny (an actual successful enqueue), not "sentences arrived": the
                // queue can fail to start or to enqueue (TTS toggle on but voice model not ready /
                // native exception), and that turn must still fall through to the legacy
                // earcon+speak below instead of going completely silent. When queuedAny is true,
                // the reply was already spoken sentence-by-sentence via the queue above -- the
                // earcon and a second full-text speak() would be noise on top of live audio.
                if (!queuedAny) earcon.ok()
                _state.value = VoiceUiState.AgentAnswer(result.text)
                // Tool outcomes make the turn auditable from the journal screen: the
                // driver sees WHICH tools ran and whether each succeeded (no emoji — DiLink).
                val toolsNote = if (result.tools.isEmpty()) "" else
                    " [инструменты: " + result.tools.joinToString(", ") { "${it.name}:${if (it.ok) "ok" else "err"}" } + "]"
                record(VoiceJournalEntry(transcript = transcript, route = VoiceJournalEntry.Route.AGENT,
                    detail = withDecodeMs(result.text + toolsNote, decodeMs), outcome = VoiceJournalEntry.Outcome.OK,
                    tools = result.tools, answer = result.text, refusal = why, asrMs = decodeMs),
                    "Agent answered: transcript=\"$transcript\" tools=${result.tools.size}")
                var didSpeak = queuedAny || fillerQueued
                if (!queuedAny && gate.ttsEnabled()) {
                    // See announce() for why this is stamped at call time, not only per-frame,
                    // and only when speak() actually enqueued playback.
                    val spoken = sanitizeForTts(result.text)
                    if (spoken.isNotEmpty() && runCatching { ttsEngine.speak(spoken) }.getOrDefault(false)) {
                        noteOwnSpeech(spoken)
                        didSpeak = true
                    }
                }
                // Orb dialog: this branch does not go through announce(), so feed the orb here.
                showAnswerHook(result.text)
                scheduleClear(result.text, didSpeak)
                // Wave P: a successful play_music closes the whole session after the reply -- the orb's
                // presence ducks the very music the agent just started. end_conversation is the driver
                // asking the agent to close; any other final answer (not a question, no failed tool:
                // the driver will rephrase) closes only with the close-after-command toggle on. Gated
                // on sessionJob so the legacy single-shot path (which has no session to close) is
                // untouched.
                val reply = queue.takeIf { queuedAny }
                if (sessionJob != null) when {
                    result.tools.any { it.name == "play_music" && it.ok } ->
                        scheduleSessionClose(REASON_PLAY_MUSIC, waitForSpeech = true, reply = reply)
                    result.tools.any { it.name == "end_conversation" && it.ok } ->
                        scheduleSessionClose("user-stop", waitForSpeech = didSpeak,
                            dwellMs = readingDwellMs(result.text, spoken = false), reply = reply)
                    !VoiceText.isQuestion(result.text) && result.tools.all { it.ok } ->
                        closeAfterCommand(result.text, didSpeak, reply)
                }
            }
            AgentResult.Disabled -> {
                earcon.fail(); _state.value = VoiceUiState.NotUnderstood(transcript)
                record(VoiceJournalEntry(transcript = transcript, route = VoiceJournalEntry.Route.REFUSED,
                    detail = withDecodeMs(transcript, decodeMs), outcome = VoiceJournalEntry.Outcome.NOT_UNDERSTOOD,
                    refusal = why, asrMs = decodeMs), "Agent disabled: transcript=\"$transcript\"")
                announce(VoiceOverlayText.notUnderstood(agentIdentity().language, transcript), "Не понял")
            }
            is AgentResult.Error -> {
                val lang = agentIdentity().language
                val reason = VoiceOverlayText.localizeKnownError(lang, result.message)
                earcon.fail(); _state.value = VoiceUiState.Blocked(reason)
                record(VoiceJournalEntry(transcript = transcript, route = VoiceJournalEntry.Route.AGENT,
                    detail = withDecodeMs(result.message, decodeMs), outcome = VoiceJournalEntry.Outcome.ERROR,
                    reason = result.message, refusal = why, asrMs = decodeMs),
                    "Agent error: ${result.message} transcript=\"$transcript\"")
                announce(VoiceOverlayText.refused(lang, transcript, reason), "Не получилось")
            }
        }
    }

    private fun sanitizeForTts(text: String): String {
        val identity = agentIdentity()
        return SpokenTextSanitizer.sanitize(text, language = identity.language, expandUnits = isOfflineTts(identity))
    }

    private fun isOfflineTts(identity: AgentIdentity): Boolean = runCatching {
        val prefs = context.getSharedPreferences("voice", Context.MODE_PRIVATE)
        val stored = prefs?.getString("tts_source", TtsRouter.OFFLINE)?.takeIf { it.isNotBlank() } ?: TtsRouter.OFFLINE
        effectiveTtsSource(stored, identity.gender, identity.language) == TtsRouter.OFFLINE
    }.getOrDefault(true)

    /** A resolved, actionable command. Decoupled from ParseResult/automation so a transcript can be
     *  resolved once (side-effect-free) and applied later — the basis of early-fire vs final routing. */
    private sealed interface Resolution {
        /** [label] is the readable command for the journal ("phrase:<id>" for a user phrase). */
        data class Cmd(val commands: List<String>, val label: String) : Resolution
        data class RelTemp(val sign: Int) : Resolution
        data class Feels(val feeling: Comfort.Feeling) : Resolution
        data class Vol(val payload: String) : Resolution
        data object Music : Resolution
        data class Navigate(val shortcut: String, val go: Boolean) : Resolution
        data object OpenNavigator : Resolution
        /** A route to a place by its name, see [RouteRequest]. */
        data class Route(val place: String) : Resolution
        /** A guessed sentence that is asked about before it runs. */
        data class DidYouSay(val sentence: String) : Resolution
        /** A dictionary question with the value known: [text] is said, nothing is dispatched. */
        data class Answer(val question: VehicleQuestion, val text: String) : Resolution
        /** Everyday small talk, see [SmallTalk]. */
        data class Chat(val id: String, val text: String) : Resolution
        /** "My window" from a seat the microphones could not tell. */
        /** [about]: the phrase the answer completes, when it is not the one that was said. */
        data class WhichWindow(val about: String? = null) : Resolution
        data class Auto(val match: VoiceAutomationMatch) : Resolution
        /** Nothing local claimed the phrase: it goes to the agent; [reason] is a VoiceRefusal code. */
        data class None(val reason: String) : Resolution

        /** The route code of the trace. */
        val route: String get() = when (this) {
            is Cmd -> if (label.startsWith("phrase:")) "phrase" else "nlu"
            is RelTemp, is Feels, is Vol, Music, is Navigate, OpenNavigator, is Route, is DidYouSay,
            is Answer, is Chat, is WhichWindow -> "nlu"
            is Auto -> "automation"
            is None -> "agent"
        }
    }

    /** Journal entry of a built-in command (parser or user phrase) outcome. */
    private fun nluEntry(transcript: String, decodeMs: Long, command: String, outcome: VoiceJournalEntry.Outcome) =
        VoiceJournalEntry(transcript = transcript, route = VoiceJournalEntry.Route.NLU,
            detail = withDecodeMs(transcript, decodeMs), outcome = outcome, command = command, asrMs = decodeMs)

    companion object {
        private const val TAG = "VoiceController"

        // Longest value one logcat summary field may carry (an automation name, an utterance).
        private const val LOG_FIELD_CHARS = 200

        /** The one-line logcat summary of a journal entry: every value flattened to one line,
         *  quotes escaped and capped, so a name with a newline or a quote cannot break it. */
        internal fun logLine(e: VoiceJournalEntry): String {
            fun v(s: String?) = s?.let { AgentTrace.clip(VoiceJournalDump.oneLine(it), LOG_FIELD_CHARS) } ?: "-"
            return "heard=\"${v(e.transcript)}\" route=${e.route.code} cmd=${v(e.command)} reason=${v(e.refusal)}"
        }

        /** The free-form detail line next to [logLine]: it may quote the transcript or an
         *  automation name, so it is flattened and capped the same way. */
        internal fun logDetail(msg: String): String =
            AgentTrace.clip(VoiceJournalDump.oneLine(msg), LOG_DETAIL_CHARS)

        private const val LOG_DETAIL_CHARS = 500

        /** An utterance heard while another one is routed: its transcript is capped like any detail. */
        internal fun busyDropLine(transcript: String): String = logDetail("Utterance dropped while busy: $transcript")

        // Dwell on a terminal state before auto-returning to Idle. Short on purpose —
        // long enough to read "не распознал", short enough to feel instant.
        private const val IDLE_RESET_DELAY_MS = 1200L

        // Wave D2: dwell before the orb dialog block ("Ты: …"/"Агент: …") is cleared, measured from
        // when the spoken answer finishes (or from when it is shown, if TTS is off).
        private const val DIALOG_CLEAR_MS = 6_000L

        // Reading dwell for an answer nobody spoke aloud: rough Russian reading speed, ~1000
        // characters per minute, with a hard cap so the block never squats on the screen.
        private const val DIALOG_READ_MS_PER_CHAR = 60L
        private const val DIALOG_READ_MAX_MS = 30_000L

        // Oldest vehicle snapshot a dictionary question is answered from; an older one goes to the agent.
        private const val ASK_MAX_SNAPSHOT_AGE_MS = 30_000L

        // Continuous session (Wave B): silence auto-stop. Wave P removed the hard session cap --
        // long conversations must never be cut off; silence is the only automatic exit.
        private const val SILENCE_AUTOSTOP_MS = 30_000L

        // Wave P play_music auto-close: how long to wait for the reply's playback to actually
        // begin (speaking=false -> true) before giving up and closing anyway. Covers offline
        // synth latency and the online 2 s per-sentence timeout with margin.
        private const val GOODBYE_DWELL_MS = 1_500L
        private const val SPEAK_START_GRACE_MS = 5_000L

        // Woken by voice: how long it listens on after the last phrase that was for us. The seat log
        // shows people take 2-5 s to go on after a reply.
        private const val WAKE_LISTEN_MS = 8_000L

        // Speech found this soon after the microphone reopened had begun before it (the detector itself
        // needs a few hundred ms).
        private const val CLIPPED_START_MS = 600L
        private const val CLIPPED_MAX_WORDS = 4

        // After "Hey BYD": long enough to notice that the command is following.
        private const val PROMPT_PAUSE_MS = 300L

        /** Its words must not be a likely answer or command: the echo filter drops what repeats them. */
        internal fun howCanIHelp(language: VoiceLanguage): String = when (language) {
            VoiceLanguage.AR -> "أقدر أساعدك إزاي؟"
            VoiceLanguage.RU -> "Чем могу помочь?"
            else -> "How can I help?"
        }

        // How long "Should I …?" waits for a yes.
        private const val OFFER_MS = 15_000L
        private const val FOG_COMMAND = "吹前挡"
        private const val COMFORT_MS = 20_000L

        // How long "Which window?" waits for its answer.
        private const val WHICH_WINDOW_MS = 20_000L

        // Session-stop reason of the play_music close; a new phrase never cancels that one.
        private const val REASON_PLAY_MUSIC = "play_music"

        // Playback window grace period after our own audio was last audible (or enqueued): the
        // tail of the agent's voice can still reach the mic (see lastSpeakingSeenMs). Not measured
        // yet (500 ms before 28.09); the "echo tail:" line logs the real tail after every reply.
        private const val TTS_ECHO_GRACE_MS = 200L

        /** Pure so it is unit-testable without a real clock/session: whether the mic currently
         *  hears our own playback -- either TTS is audible right now, or we're still inside the
         *  post-speech grace window. */
        internal fun inPlaybackWindow(nowMs: Long, windowEndMs: Long, audible: Boolean): Boolean =
            audible || nowMs < windowEndMs
    }
}

/** Capture-thread mark attached to each mic frame: whether playback gated it and when it was read. */
internal data class FrameMark(val gated: Boolean, val capturedAtMs: Long)

/** Control-flow signal to auto-stop the continuous session on prolonged silence. A
 *  CancellationException so it tears down the collect chain (mic, VAD, recognizer) cleanly. */
private object StopSession : CancellationException("voice-session-silence-timeout")
