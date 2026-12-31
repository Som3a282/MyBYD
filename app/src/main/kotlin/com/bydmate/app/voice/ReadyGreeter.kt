package com.bydmate.app.voice

import android.content.Context
import android.os.SystemClock
import android.util.Log
import com.bydmate.app.data.remote.DiParsData
import com.bydmate.app.data.vehicle.HelperClient
import com.bydmate.app.diagnostics.Trace
import com.bydmate.app.diagnostics.TraceArea
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/** Runs [ReadyGreetingLatch] over the car's readings and speaks through the assistant's voice. */
@Singleton
@Suppress("TooManyFunctions") // one per event of the service, all about the same greeting
class ReadyGreeter @Inject constructor(
    @ApplicationContext context: Context,
    private val voiceActions: dagger.Lazy<VoiceAutomationActions>,
    private val helper: dagger.Lazy<HelperClient>,
) {
    private val prefs = context.getSharedPreferences("voice", Context.MODE_PRIVATE)
    private val latch = ReadyGreetingLatch(
        lastReadyAtMs = prefs.getLong(ReadyGreetingLatch.KEY_LAST_READY, 0L),
        lastWelcomeAtMs = prefs.getLong(ReadyGreetingLatch.KEY_LAST_WELCOME, 0L),
    )
    private var savedReadyAtMs = 0L
    @Volatile private var screenOffAtMs = 0L
    private var loggedPower: Int? = null

    /** Without car data (wireless ADB is off after a reboot) nobody can say "ready", only "welcome". */
    fun onServiceStart(scope: CoroutineScope) {
        welcomeUnlessCarTalks(scope)
        // Whatever started the app: the helper must watch for the next start of the car.
        scope.launch {
            repeat(WATCH_TRIES) {
                if (startedAt() != null) return@launch
                delay(WATCH_RETRY_MS)
            }
        }
    }

    private suspend fun startedAt(): Long? = helper.get().carStartedAt()

    /** [trigger] is what started the service. The car closes every app at ignition-off and sends a boot
     *  event at the next start; an app that only crashed on the way comes back without one. */
    fun onStartTrigger(scope: CoroutineScope, trigger: String) {
        if (CAR_START_TRIGGERS.none { trigger.endsWith(it) }) return
        synchronized(latch) { latch.onCarStart(System.currentTimeMillis()) }
        scope.launch { askHelper() }
    }

    /** A brake pressed at once starts the car before the app is up: only the helper saw it. */
    private suspend fun askHelper() {
        val until = SystemClock.elapsedRealtime() + ASK_MS
        while (SystemClock.elapsedRealtime() < until && synchronized(latch) { latch.waiting }) {
            val at = startedAt() ?: 0L
            val due = synchronized(latch) { latch.onHelperStart(at, prefs.getLong(KEY_GREETED_START, 0L), SystemClock.elapsedRealtime()) }
            if (due == true) greet("helper")
            if (due != null) return
            delay(ASK_EVERY_MS)
        }
    }

    private suspend fun greet(by: String) {
        prefs.edit().putLong(KEY_GREETED_START, SystemClock.elapsedRealtime()).apply()
        Log.i(TAG, "car became ready: by=$by greeting on=${enabled()}")
        if (!enabled()) return
        say("ready", ReadyGreetingText.ready(language(), prefs.getString(ReadyGreetingLatch.KEY_TEXT, null)))
    }

    fun onScreenOff() {
        screenOffAtMs = System.currentTimeMillis()
    }

    /** The head unit slept with the car: the app goes on without a new start, but the car data may be gone. */
    fun onScreenOn(scope: CoroutineScope) {
        val offAt = screenOffAtMs
        screenOffAtMs = 0L
        if (offAt != 0L && System.currentTimeMillis() - offAt >= SLEPT_MS) welcomeUnlessCarTalks(scope)
    }

    private fun welcomeUnlessCarTalks(scope: CoroutineScope) {
        scope.launch {
            delay(WELCOME_AFTER_MS)
            val now = System.currentTimeMillis()
            if (!enabled() || !synchronized(latch) { latch.welcomeDue(now) }) return@launch
            prefs.edit().putLong(ReadyGreetingLatch.KEY_LAST_WELCOME, now).apply()
            say("welcome", ReadyGreetingText.welcome(language()))
        }
    }

    /** Runs with the option off too, so turning it on mid-drive does not greet at once. */
    @Synchronized
    fun onSample(scope: CoroutineScope, data: DiParsData) {
        val now = System.currentTimeMillis()
        if (data.powerState != loggedPower) {
            Log.i(TAG, "power $loggedPower -> ${data.powerState}, speed=${data.speed} gear=${data.gear}")
            Trace.event(TraceArea.VOICE, "car-power", "from" to loggedPower, "to" to data.powerState, "speed" to data.speed)
            loggedPower = data.powerState
        }
        val due = synchronized(latch) { latch.onSample(now, StartReading(data.powerState, data.speed, data.gear, data.pedalBrake)) }
        // Not saved while the start is still waited for: an app killed meanwhile must go on waiting.
        val onTheWay = data.powerState == ReadyGreetingLatch.POWER_READY && !latch.waiting
        if (onTheWay && (due || now - savedReadyAtMs >= SAVE_EVERY_MS)) {
            savedReadyAtMs = now
            prefs.edit().putLong(ReadyGreetingLatch.KEY_LAST_READY, now).apply()
        }
        if (!due) return
        scope.launch { greet("app") }
    }

    /** The voice loads for some seconds after a cold start, and a live conversation goes first. */
    private suspend fun say(kind: String, text: String) {
        repeat(ATTEMPTS) { attempt ->
            val result = voiceActions.get().speak(text)
            Log.i(TAG, "greeting $kind: attempt=${attempt + 1} ok=${result.success} reason=${result.reason}")
            Trace.event(TraceArea.VOICE, "greeting", "kind" to kind, "ok" to result.success, "why" to result.reason)
            if (result.success) return
            delay(RETRY_MS)
        }
    }

    /** The sentences above, for the voice to make them ahead of time. */
    fun phrases(): List<String> = if (!enabled()) emptyList() else listOf(
        ReadyGreetingText.ready(language(), prefs.getString(ReadyGreetingLatch.KEY_TEXT, null)),
        ReadyGreetingText.welcome(language()),
    )

    private fun enabled(): Boolean = prefs.getBoolean(ReadyGreetingLatch.KEY_ENABLED, false)

    private fun language(): VoiceLanguage = VoiceLanguage.fromCode(prefs.getString(VoiceLanguage.PREF_KEY, null))

    private companion object {
        const val TAG = "ReadyGreeter"
        const val WELCOME_AFTER_MS = 15_000L
        val CAR_START_TRIGGERS = listOf(":BOOT_COMPLETED", ":QUICKBOOT_POWERON")
        const val SLEPT_MS = 60_000L
        const val SAVE_EVERY_MS = 20_000L
        const val ATTEMPTS = 6
        const val RETRY_MS = 5_000L
        const val KEY_GREETED_START = "ready_greeting_start_elapsed_ms"
        const val ASK_MS = 60_000L
        const val ASK_EVERY_MS = 1_000L
        const val WATCH_TRIES = 30
        const val WATCH_RETRY_MS = 10_000L
    }
}
