package com.bydmate.app.voice

import android.content.Context
import android.media.AudioManager
import android.os.Debug
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import com.bydmate.app.diagnostics.Trace
import com.bydmate.app.diagnostics.TraceArea
import com.bydmate.app.service.TrackingService
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.KeywordSpotter
import com.k2fsa.sherpa.onnx.KeywordSpotterConfig
import com.k2fsa.sherpa.onnx.OnlineModelConfig
import com.k2fsa.sherpa.onnx.OnlineTransducerModelConfig
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.concurrent.thread

/** Isolates the native keyword spotter, see [RecognizerHandle]. */
internal interface WakeSpotter {
    /** True when the wake phrase ended in the sound given so far. */
    fun accept(pcm: ShortArray): Boolean
    fun reset()
    fun close()
}

/** sherpa-onnx keyword spotter on the model bundled in assets/wake: works without any download. */
private class RealWakeSpotter(context: Context) : WakeSpotter {
    private val spotter = KeywordSpotter(
        assetManager = context.assets,
        config = KeywordSpotterConfig(
            featConfig = FeatureConfig(sampleRate = GigaAmAsrEngine.SAMPLE_RATE, featureDim = 80),
            modelConfig = OnlineModelConfig(
                transducer = OnlineTransducerModelConfig(
                    encoder = "wake/encoder.int8.onnx", decoder = "wake/decoder.onnx", joiner = "wake/joiner.int8.onnx",
                ),
                tokens = "wake/tokens.txt",
                numThreads = 1,
                modelType = "zipformer2",
            ),
            keywordsFile = "wake/keywords.txt",
        ),
    )
    private var stream = spotter.createStream("")

    override fun accept(pcm: ShortArray): Boolean {
        stream.acceptWaveform(FloatArray(pcm.size) { pcm[it] / 32768f }, GigaAmAsrEngine.SAMPLE_RATE)
        var heard = false
        while (spotter.isReady(stream)) {
            spotter.decode(stream)
            if (spotter.getResult(stream).keyword.isNotBlank()) {
                heard = true
                spotter.reset(stream)
            }
        }
        return heard
    }

    /** A fresh stream: sound from before a pause must not join up with sound after it. */
    override fun reset() {
        stream.release()
        stream = spotter.createStream("")
    }

    override fun close() {
        stream.release()
        spotter.release()
    }
}

/**
 * Waits for "Hey BYD" while the car is on and no conversation runs. Unlike a session it neither lowers
 * the music nor takes audio focus. When the phrase comes, or the wheel button is pressed, the running
 * microphone is handed to the session together with the sound since then, so a command said in the same
 * breath is not cut. Nothing is stored: only the last [RING_CHUNKS] reads are kept in memory.
 */
@Singleton
class WakeListener @Inject @Suppress("LongParameterList") constructor(
    @ApplicationContext private val context: Context,
    private val audioCapture: AudioCapture,
    private val gate: VoiceGate,
    private val controller: VoiceController,
    private val ttsEngine: TtsEngine,
    private val asr: ContinuousAsr,
) {
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val powerManager = context.getSystemService(Context.POWER_SERVICE) as PowerManager
    // A model that kills the process while loading must not do it again at every start of the service.
    private val loadGuard = AsrLoadGuard(context.getSharedPreferences("wake_load_guard", Context.MODE_PRIVATE))
    private val request = AtomicReference<CompletableFuture<LiveMic?>?>()
    private var listening: Listening? = null
    @Volatile private var holdsMic = false
    private val returned = AtomicReference<LiveMic?>()

    @Synchronized
    fun start() {
        if (listening != null) return
        if (loadGuard.isTripped()) {
            Log.w(TAG, "the wake model crashed the app before: option turned off")
            Trace.event(TraceArea.VOICE, "wake-crashed")
            context.getSharedPreferences("voice", Context.MODE_PRIVATE)
                .edit().putBoolean(AudioCapture.KEY_WAKE_WORD, false).apply()
            loadGuard.reset()
        }
        audioCapture.idleMic = ::handOver
        audioCapture.idleMicBack = ::takeBack
        listening = Listening().also { thread(name = "wake-listener", isDaemon = true) { it.run() } }
    }

    @Synchronized
    fun stop() {
        audioCapture.idleMic = null
        audioCapture.idleMicBack = null
        listening?.stopped = true
        listening = null
    }

    /** Called by a starting session, on its thread: the running microphone, or null to open its own. */
    private fun handOver(): LiveMic? {
        if (!holdsMic) return null
        val answer = CompletableFuture<LiveMic?>()
        request.set(answer)
        return runCatching { answer.get(HAND_OVER_MS, TimeUnit.MILLISECONDS) }.getOrElse {
            // Lost the race by a hair: the microphone is ours after all.
            if (answer.cancel(false)) null else answer.getNow(null)
        }
    }

    /** Called when a session ends: it keeps recording for us instead of being closed and opened again. */
    @Synchronized
    private fun takeBack(mic: LiveMic): Boolean =
        listening != null && !holdsMic && wanted() && returned.compareAndSet(null, mic)

    private fun wanted(): Boolean =
        gate.isEnabled() && gate.wakeWord() && audioManager.mode == AudioManager.MODE_NORMAL && carOn() && asr.isReady()

    /** Without fresh car data (wireless ADB is off after a reboot) a lit screen stands for a car that is on. */
    private fun carOn(): Boolean {
        val power = TrackingService.lastData.value?.powerState
        val fresh = System.currentTimeMillis() - TrackingService.lastDataAtMs < FRESH_DATA_MS
        return if (power != null && fresh) power != 0 else powerManager.isInteractive
    }

    /** Everything one run of the listening thread owns. */
    @Suppress("TooManyFunctions")
    private inner class Listening {
        @Volatile var stopped = false
        private var spotter: WakeSpotter? = null
        private var mic: LiveMic? = null
        private var split: (ShortArray, Int) -> Pair<ShortArray, SeatLevels?> = { b, n -> b.copyOf(n) to null }
        private val ring = ArrayDeque<ShortArray>()
        private val heard = ArrayDeque<ShortArray>()
        private val onset = SpeechOnset()
        private var wordChecks = 0
        private val levels = ArrayDeque<SeatLevels>()
        private var sessionSinceMs = 0L
        private var chunks = 0
        private var silenced = false
        private val load = CpuShare()

        fun run() {
            while (!stopped) {
                runCatching { step() }.onFailure {
                    Log.w(TAG, "wake listening failed: ${it.message}")
                    closeMic()
                    Thread.sleep(RETRY_MS)
                }
            }
            closeMic()
            returned.getAndSet(null)?.let(audioCapture::close)
            spotter?.close()
        }

        private fun step() {
            // Given back while a new one was already being opened: only one may record.
            if (mic != null) returned.getAndSet(null)?.let(audioCapture::close)
            val inSession = controller.sessionActive()
            val live = mic
            when {
                live == null && returned.get() != null -> returned.getAndSet(null)?.let { use(it) }
                live == null && inSession -> Thread.sleep(SESSION_POLL_MS)
                live == null && !wanted() -> Thread.sleep(IDLE_MS)
                live == null -> openMic()
                inSession -> waitForSession(live)
                chunks % CHECK_EVERY == CHECK_EVERY - 1 && !stillGood(live) -> closeMic()
                else -> listen(live)
            }
        }

        private fun openMic() {
            val opened = audioCapture.openForWake()
            if (opened == null) {
                Log.w(TAG, "microphone not available, trying again later")
                Thread.sleep(RETRY_MS)
                return
            }
            use(opened)
        }

        private fun use(opened: LiveMic) {
            mic = opened
            val spot = spotter ?: load().also { spotter = it }
            split = audioCapture.splitterFor(opened.seats)
            spot.reset()
            forget()
            chunks = 0
            sessionSinceMs = 0L
            holdsMic = true
            Log.i(TAG, "listening: seats=${opened.seats}")
            Trace.event(TraceArea.VOICE, "wake-listening", "seats" to opened.seats)
        }

        private fun forget() {
            ring.clear()
            heard.clear()
            levels.clear()
            onset.reset()
        }

        /** The first sound is part of the test: a bad model can also fail on use. */
        private fun load(): WakeSpotter {
            loadGuard.noteLoadBegin(AsrLoadGuard.ARTIFACT_RECOGNIZER)
            val loaded = RealWakeSpotter(context)
            loaded.accept(ShortArray(GigaAmAsrEngine.SAMPLE_RATE))
            loadGuard.noteLoadSuccess(AsrLoadGuard.ARTIFACT_RECOGNIZER)
            return loaded
        }

        private fun closeMic() {
            holdsMic = false
            mic?.let { audioCapture.close(it) }
            if (mic != null) Log.i(TAG, "not listening")
            mic = null
            request.getAndSet(null)?.complete(null)
        }

        private fun stillGood(live: LiveMic): Boolean {
            val now = live.record.activeRecordingConfiguration?.isClientSilenced == true
            if (now != silenced) {
                silenced = now
                Log.w(TAG, "microphone muted by the system: $now")
                Trace.event(TraceArea.VOICE, "wake-muted", "muted" to now)
            }
            if (load.log()) {
                Log.i(TAG, "words read: $wordChecks, voice over noise ${onset.peaks()}")
                wordChecks = 0
            }
            return wanted() && live.seats == audioCapture.seatsWanted(live)
        }

        private fun read(live: LiveMic): ShortArray {
            val buf = ShortArray(live.chunkSamples)
            val n = live.record.read(buf, 0, buf.size)
            check(n > 0) { "microphone read returned $n" }
            chunks++
            return if (n == buf.size) buf else buf.copyOf(n)
        }

        private fun listen(live: LiveMic) {
            val raw = read(live)
            sessionSinceMs = 0L
            // Our own voice says "BYD" too, and must not wake us.
            if (ttsEngine.audible()) {
                if (ring.isNotEmpty()) spotter?.reset()
                forget()
                return
            }
            keep(raw, RING_CHUNKS)
            val (mono, seats) = split(raw, raw.size)
            heard.addLast(mono)
            while (heard.size > RING_CHUNKS) heard.removeFirst()
            seats?.let {
                levels.addLast(it)
                while (levels.size > SEAT_CHUNKS) levels.removeFirst()
            }
            val spotted = spotter?.accept(mono) == true
            val called = onset.push(mono) && !spotted && nameInWords()
            if (!spotted && !called) return
            val seat = speaker()
            Log.i(TAG, "wake phrase heard: by=${if (spotted) "sound" else "words"} ${seat.log}")
            Trace.event(TraceArea.VOICE, "wake", "seat" to (seat.seat ?: "unsure"))
            sessionSinceMs = SystemClock.elapsedRealtime()
            if (!controller.onWakeWord(seat.seat)) sessionSinceMs = 0L
        }

        /** The sound detector misses about half of the real calls; the recognizer knows the name far better
         *  but is too costly to run all the time, so it only reads the first words after a pause. */
        private fun nameInWords(): Boolean {
            wordChecks++
            val samples = FloatArray(heard.sumOf { it.size })
            var at = 0
            heard.forEach { part -> part.forEach { samples[at++] = it / 32768f } }
            return WakePhrase.after(asr.quickText(samples)) != null
        }

        private fun speaker(): SeatTracker.Verdict = SeatTracker().run {
            onSpeechStart()
            levels.forEach(::onFrame)
            onUtterance()
        }

        private fun keep(raw: ShortArray, max: Int) {
            ring.addLast(raw)
            while (ring.size > max) ring.removeFirst()
        }

        /** A session is starting: keep recording until it takes the microphone. */
        private fun waitForSession(live: LiveMic) {
            val now = SystemClock.elapsedRealtime()
            if (sessionSinceMs == 0L) {
                // The wheel button: what was said before the press is not for us.
                sessionSinceMs = now
                ring.clear()
            }
            val asked = request.getAndSet(null)
            if (asked != null) {
                holdsMic = false
                if (asked.complete(LiveMic(live.record, live.seats, ring.toList()))) {
                    mic = null
                    return
                }
                holdsMic = true
            }
            if (now - sessionSinceMs > SESSION_WAIT_MS) closeMic() else keep(read(live), HAND_OVER_CHUNKS)
        }
    }

    /** Share of one processor core this thread uses, logged rarely: the car's own cost of always listening. */
    private class CpuShare {
        private var cpuNs = 0L
        private var atMs = 0L

        /** True when it was time for the line. */
        fun log(): Boolean {
            val now = SystemClock.elapsedRealtime()
            if (atMs != 0L && now - atMs < LOG_EVERY_MS) return false
            val cpu = Debug.threadCpuTimeNanos()
            if (atMs != 0L) Log.i(TAG, "load: ${(cpu - cpuNs) / NANOS_PER_HUNDREDTH_MS / (now - atMs)}% of one core")
            cpuNs = cpu
            atMs = now
            return true
        }
    }

    private companion object {
        const val TAG = "WakeListener"
        const val IDLE_MS = 500L
        const val SESSION_POLL_MS = 100L
        const val RETRY_MS = 10_000L
        const val HAND_OVER_MS = 500L
        const val SESSION_WAIT_MS = 4_000L
        const val FRESH_DATA_MS = 120_000L
        const val LOG_EVERY_MS = 60_000L
        const val NANOS_PER_HUNDREDTH_MS = 10_000L

        /** 100 ms reads. The phrase itself is about a second, and it is noticed a little after its end. */
        const val RING_CHUNKS = 20
        const val HAND_OVER_CHUNKS = 50
        const val SEAT_CHUNKS = 12
        const val CHECK_EVERY = 10
    }
}
