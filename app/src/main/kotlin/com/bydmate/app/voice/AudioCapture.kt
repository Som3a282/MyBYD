package com.bydmate.app.voice

import android.content.SharedPreferences
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import android.util.Log
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.callbackFlow
import kotlin.concurrent.thread

@Suppress("TooManyFunctions")
class AudioCapture(
    private val audioManager: AudioManager,
    private val prefs: SharedPreferences,
    // Owns the media duck while a firmware voice duck lease is live (#353).
    private val autoVoiceDuck: AutoVoiceDuck = AutoVoiceDuck.OFF,
) {

    companion object {
        private const val SAMPLE_RATE = 16000
        // 100 ms of mono PCM16 @ 16 kHz. Reading in small fixed chunks (not minBuf/2 ~ 500 ms) gives
        // the recognizer ~10 partials/sec, which is what makes early-fire feel instant.
        internal const val READ_CHUNK = 1600
        private const val WAKE_BUFFER_FACTOR = 4
        private const val GIVE_BACK_MS = 300L
        internal const val READ_CHUNK_MS = READ_CHUNK * 1000L / SAMPLE_RATE
        // Frames spoken while a cloud recognition request runs wait here (trySend drops the
        // newest once it is full): 15 s outlasts the 10 s request cap plus the VAD's closing
        // silence. The default of 64 frames held only 6.4 s.
        internal const val CAPTURE_BUFFER_FRAMES = 150
        // VOICE_RECOGNITION, VOICE_COMMUNICATION, MIC, UNPROCESSED, DEFAULT
        private val SOURCES = intArrayOf(
            MediaRecorder.AudioSource.VOICE_RECOGNITION,    // 6
            MediaRecorder.AudioSource.VOICE_COMMUNICATION,  // 7
            MediaRecorder.AudioSource.MIC,                  // 1
            MediaRecorder.AudioSource.UNPROCESSED,          // 9
            MediaRecorder.AudioSource.DEFAULT,              // 0
        )
        internal const val DUCK_VOLUME_INDEX = 1
        private const val TAG = "AudioCapture"
        // Pre-duck media volume survives process death here; restoreStuckDuck() reads it
        // at service start (stuck-quiet media after a crash / APK update mid session).
        internal const val KEY_PRE_DUCK_VOLUME = "pre_duck_volume"
        /** Option "know who is speaking": listen on every seat's microphone. */
        internal const val KEY_SEAT_AWARE = "seat_aware"
        /** Option "wake up with Hey BYD", see [WakeListener]. */
        internal const val KEY_WAKE_WORD = "wake_word"
    }

    /** The microphone [WakeListener] keeps running, taken over by a session instead of opening its own. */
    @Volatile internal var idleMic: (() -> LiveMic?)? = null

    /** Offers [WakeListener] its microphone back when the session ends, so a call right then is heard. */
    @Volatile internal var idleMicBack: ((LiveMic) -> Boolean)? = null

    /** A running microphone for [WakeListener]: no focus and no quieter music, unlike [captureSession]. */
    internal fun openForWake(): LiveMic? {
        // About 2 s: nobody reads while the session starts and takes the microphone over.
        val mic = openMic(minBuffer() * WAKE_BUFFER_FACTOR) ?: return null
        val started = runCatching {
            if (!mic.seats) mic.record.startRecording()
            mic.record.recordingState == AudioRecord.RECORDSTATE_RECORDING
        }.getOrDefault(false)
        if (started) return mic
        runCatching { mic.record.release() }
        return null
    }

    /** The seat microphones when wanted and there, else the ordinary one (not started yet). */
    private fun openMic(minBuf: Int): LiveMic? =
        openSeatRecordIfWanted(minBuf)?.let { LiveMic(it, seats = true) }
            ?: openRecord(minBuf)?.let { LiveMic(it, seats = false) }

    internal fun close(mic: LiveMic) {
        runCatching { mic.record.stop() }
        runCatching { mic.record.release() }
    }

    /** What [mic] should be by the option now; a head unit without seat microphones keeps the one it has. */
    internal fun seatsWanted(mic: LiveMic): Boolean {
        val wanted = prefs.getBoolean(KEY_SEAT_AWARE, false)
        return if (wanted && !mic.seats && seatRecordRefused) false else wanted
    }

    @Volatile private var seatRecordRefused = false

    private fun minBuffer(): Int = AudioRecord.getMinBufferSize(
        SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT
    ).coerceAtLeast(SAMPLE_RATE) // ~0.5s

    // Depth of nested active ducks (session-level duck, per-listen-window ducks, speak
    // ducks - strictly LIFO in practice). Non-zero = a live duck in THIS process owns the
    // volume and a restore is still coming. A single boolean cannot model this: the inner
    // window restore would drop ownership while the outer session duck still awaits its
    // restore, so an explicit set landing between them would never register and the
    // teardown would revert it. Resets to 0 on process death - which is exactly the only
    // case where the persisted marker should be acted on by restoreStuckDuck().
    // Guarded by duckLock.
    private var duckDepth = 0

    // The volume the active duck stack will ultimately restore. Seeded by every acting
    // duckMusic(), replaced by applyExplicitVolume() when the user explicitly sets a
    // volume mid-session, read by every restore but cleared only by the OUTERMOST one
    // (depth back to 0) - inner window restores must not rob the session teardown of the
    // user's latest level. Guarded by duckLock.
    private var pendingRestore: Int? = null

    // Serializes duckMusic / restoreMusic / applyExplicitVolume / pendingRestoreVolume.
    // Without it, a session teardown racing an explicit volume command can interleave
    // between the command's setStreamVolume and its restore-target registration and
    // silently revert the user's choice.
    private val duckLock = Any()

    // No caller-side endpointing: end-of-speech is decided by the recognizer's VAD (GigaAmAsrEngine), not
    // an energy/silence heuristic here. The old RMS gate closed the window ~800 ms in if the user
    // hadn't started talking loudly yet, cutting them off mid-phrase. [maxMs] is only a safety
    // backstop so the mic can't stay open forever (e.g. continuous noise with no VAD endpoint).
    // [mark] runs on the capture thread right after each read, with the samples just read, so it
    // describes the moment the audio was captured -- frames can wait in the channel while the
    // consumer blocks (a decode).
    fun <T> captureSession(maxMs: Long = 8000, mark: (ShortArray) -> T): Flow<MicFrame<T>> = callbackFlow {
        val minBuf = minBuffer()

        // Duck background media FIRST so it drops the instant the user triggers voice. DiLink's
        // media player ignores audio-focus ducking, so the MAY_DUCK request below is not enough —
        // we lower STREAM_MUSIC directly and restore it on every exit path. duckedFrom holds the
        // pre-duck volume to restore, or null if nothing was ducked (no music / already low).
        // Ducking must precede openRecord(): that iterates up to 5 mic sources and would otherwise
        // delay the volume drop by a perceptible beat. While a firmware duck lease is live, the
        // duck goes through AutoVoiceDuck: STREAM_MUSIC stays put once the firmware ducks (on
        // external-amp cars its volume is the amp's), and a late apply restores it (#353).
        val nested = autoVoiceDuck.nest(::duckMusic, ::restoreMusic)
        val duckedFrom = if (nested == null) duckMusic() else null
        if (nested != null) Log.i(TAG, "captureSession: media duck left to the firmware voice duck lease")
        val restoreDuck = { if (nested != null) autoVoiceDuck.deactivate(nested) else restoreMusic(duckedFrom) }

        // If the mic cannot open, restore the volume we just ducked before bailing — otherwise
        // media would stay stuck at the duck level with no listen window to justify it.
        val lent = borrowMic()
        val live = lent ?: openMic(minBuf) ?: run {
            restoreDuck()
            close(IllegalStateException("mic unavailable"))
            return@callbackFlow
        }
        val record = live.record

        // Fix C — release the already-initialized AudioRecord and abandon focus if
        // requestAudioFocus or startRecording throw (otherwise both resources leak
        // because awaitClose has not been registered yet at this point).
        try {
            audioManager.requestAudioFocus(null, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            // openSeatRecord() and the wake listener give a record that already runs.
            if (record.recordingState != AudioRecord.RECORDSTATE_RECORDING) record.startRecording()
        } catch (t: Throwable) {
            runCatching { record.release() }
            runCatching { audioManager.abandonAudioFocus(null) }
            restoreDuck()
            close(t)
            return@callbackFlow
        }

        val worker = thread(name = "voice-capture") {
            val split = splitterFor(live.seats)
            val buf = ShortArray(READ_CHUNK * record.channelCount.coerceAtLeast(1))
            val start = System.nanoTime()
            try {
                // Said before the session was up: the wake phrase and what followed it.
                live.recorded.forEach {
                    val (pcm, levels) = split(it, it.size)
                    trySend(MicFrame(pcm, mark(pcm), levels))
                }
                while (!isClosedForSend) {
                    val n = record.read(buf, 0, buf.size)
                    if (n > 0) {
                        val (pcm, levels) = split(buf, n)
                        trySend(MicFrame(pcm, mark(pcm), levels))
                    }
                    if ((System.nanoTime() - start) / 1_000_000 >= maxMs) break
                }
            } finally {
                close()
            }
        }

        awaitClose {
            giveBackOrClose(live, lent, worker)
            // Each cleanup step is independent: a throw in one must not skip the
            // volume restore below (otherwise media stays ducked at 15%).
            runCatching { audioManager.abandonAudioFocus(null) }
            restoreDuck()
            worker.interrupt()
        }
    }.buffer(CAPTURE_BUFFER_FRAMES)

    private fun giveBackOrClose(live: LiveMic, lent: LiveMic?, worker: Thread) {
        if (!giveBack(lent, worker)) close(live)
    }

    private fun borrowMic(): LiveMic? = runCatching { idleMic?.invoke() }.getOrNull()

    /** The capture thread must be done with the microphone first; it reads 100 ms at a time. */
    private fun giveBack(mic: LiveMic?, worker: Thread): Boolean {
        val back = idleMicBack
        if (mic == null || back == null) return false
        runCatching { worker.join(GIVE_BACK_MS) }
        if (worker.isAlive) return false
        return runCatching {
            mic.record.recordingState == AudioRecord.RECORDSTATE_RECORDING && back(LiveMic(mic.record, mic.seats))
        }.getOrDefault(false)
    }

    /** Lower background media so it doesn't drown out the speaker / force the user to
     *  shout into the mic. Only acts when music is actually playing and louder than the
     *  duck target. Returns the pre-duck volume to restore later, or null if nothing
     *  was changed (so restoreMusic is a no-op and never bumps volume up unexpectedly). */
    // internal for direct unit tests
    internal fun duckMusic(): Int? = synchronized(duckLock) {
        if (!audioManager.isMusicActive) return null
        val saved = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
        // Near-zero, not 15%: DiLink's MUSIC scale is 0..39, so 15% (~index 5) is still clearly
        // audible over the mic and over the agent's own replies (field defect APK 336). Index 1
        // keeps playback alive (position keeps advancing) while being effectively silent.
        val target = DUCK_VOLUME_INDEX
        if (saved <= target) return null
        val applied = runCatching {
            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
        }.isSuccess
        if (!applied) return null
        duckDepth++
        pendingRestore = saved
        prefs.edit().putInt(KEY_PRE_DUCK_VOLUME, saved).apply()
        Log.i(TAG, "duckMusic: $saved -> $target")
        return saved
    }

    /** Restore the media volume captured by duckMusic(), or the explicit mid-session override. No-op if nothing was ducked. */
    // internal for direct unit tests
    internal fun restoreMusic(saved: Int?): Unit = synchronized(duckLock) {
        saved ?: return
        duckDepth = (duckDepth - 1).coerceAtLeast(0)
        val target = pendingRestore ?: saved
        val restored = runCatching {
            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
        }.isSuccess
        if (duckDepth == 0) {
            pendingRestore = null
            // Volume first, marker second: if the process dies in between, the marker is
            // still there for restoreStuckDuck(). And if the physical restore failed, the
            // kept marker is the only remaining chance to unstick the volume at next start.
            if (restored) prefs.edit().remove(KEY_PRE_DUCK_VOLUME).apply()
        }
        Log.i(TAG, "restoreMusic: -> $target (depth $duckDepth, restored=$restored)")
    }

    /** The volume the live duck will restore, or null when no duck is active. Lets
     *  media_volume commands resolve "+N"/"-N" against the volume the USER perceives
     *  (the pre-duck one), not the near-zero duck level. */
    fun pendingRestoreVolume(): Int? = synchronized(duckLock) {
        if (duckDepth > 0) pendingRestore else null
    }

    /** Explicitly set the media volume on behalf of the user (agent/automation
     *  media_volume). Atomic with the duck lifecycle: when a live duck owns the volume,
     *  the level also becomes the value every later restore returns to (and the
     *  persisted stuck-duck marker, so a crash mid-session restores the user's choice
     *  too). Setting the stream and registering the restore target under one lock closes
     *  the race where a session teardown lands between the two and reverts the set. */
    fun applyExplicitVolume(level: Int): Unit = synchronized(duckLock) {
        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, level, 0)
        if (duckDepth > 0) {
            pendingRestore = level
            prefs.edit().putInt(KEY_PRE_DUCK_VOLUME, level).apply()
            Log.i(TAG, "applyExplicitVolume: -> $level (registered as duck restore target)")
        } else {
            Log.i(TAG, "applyExplicitVolume: -> $level")
        }
    }

    /**
     * One-shot recovery at service start: if the process died between duckMusic() and
     * restoreMusic(), media volume is stuck near zero and no later session can raise it
     * back (duckMusic() no-ops at or below the duck level). Restores the persisted
     * pre-duck volume, but only while the current volume is still at/below the duck
     * level — a volume the user already raised by hand always wins.
     */
    fun restoreStuckDuck() {
        // The persisted marker is only trustworthy after a real process death. When the
        // service is recreated inside a living process (task swiped from recents ->
        // WorkManager restart) an active voice session may still own the duck — restoring
        // here would blast music mid-reply; the session's own restoreMusic() handles it.
        if (synchronized(duckLock) { duckDepth > 0 }) {
            Log.i(TAG, "restoreStuckDuck: skipped, duck owned by a live session in this process")
            return
        }
        val saved = prefs.getInt(KEY_PRE_DUCK_VOLUME, -1)
        if (saved < 0) return
        val cur = runCatching { audioManager.getStreamVolume(AudioManager.STREAM_MUSIC) }.getOrNull()
        if (cur != null && cur <= DUCK_VOLUME_INDEX) {
            runCatching { audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, saved, 0) }
            Log.i(TAG, "restoreStuckDuck: volume stuck at $cur, restored to $saved")
        } else {
            Log.i(TAG, "restoreStuckDuck: pending $saved dropped (current volume $cur)")
        }
        prefs.edit().remove(KEY_PRE_DUCK_VOLUME).apply()
    }

    private fun openSeatRecordIfWanted(minBuf: Int): AudioRecord? =
        if (prefs.getBoolean(KEY_SEAT_AWARE, false)) openSeatRecord(minBuf) else null

    /** What the recognizer hears of one read, and how loud each seat was when they are known. */
    internal fun splitterFor(seats: Boolean): (ShortArray, Int) -> Pair<ShortArray, SeatLevels?> {
        if (!seats) return { buf, n -> buf.copyOf(n) to null }
        val splitter = SeatMicSplitter()
        return { buf, n -> splitter.split(buf, n) }
    }

    /** All the car's microphones at once, already recording, or null when this head unit does not
     *  give them: the caller then listens the ordinary way and the seat stays unknown. */
    @android.annotation.SuppressLint("MissingPermission") // same gate as openRecord: a refusal throws and is caught
    private fun openSeatRecord(minBuf: Int): AudioRecord? {
        var record: AudioRecord? = null
        val opened = runCatching {
            record = AudioRecord.Builder()
                .setAudioSource(MediaRecorder.AudioSource.VOICE_RECOGNITION)
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setSampleRate(SAMPLE_RATE)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setChannelIndexMask(SeatMicSplitter.CHANNEL_INDEX_MASK)
                        .build(),
                )
                .setBufferSizeInBytes(minBuf * SeatMicSplitter.CHANNELS)
                .build()
            record?.startRecording()
            record?.state == AudioRecord.STATE_INITIALIZED &&
                record?.channelCount == SeatMicSplitter.CHANNELS &&
                record?.recordingState == AudioRecord.RECORDSTATE_RECORDING
        }.onFailure { Log.w(TAG, "seat microphones: ${it.message}") }.getOrDefault(false)
        seatRecordRefused = !opened
        if (opened) {
            Log.i(TAG, "seat microphones: open")
            return record
        }
        Log.w(TAG, "seat microphones: not available, listening on one")
        runCatching { record?.release() }
        return null
    }

    private fun openRecord(minBuf: Int): AudioRecord? {
        for (src in SOURCES) {
            val r = runCatching {
                AudioRecord(src, SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, minBuf)
            }.getOrNull()
            if (r != null && r.state == AudioRecord.STATE_INITIALIZED) return r
            r?.release()
        }
        return null
    }
}

/** A microphone that already records, and the raw reads ([chunkSamples] each) not used yet. */
internal class LiveMic(val record: AudioRecord, val seats: Boolean, val recorded: List<ShortArray> = emptyList()) {
    val chunkSamples: Int get() = AudioCapture.READ_CHUNK * record.channelCount.coerceAtLeast(1)
}

/** One mic read and the caller's [AudioCapture.captureSession] mark taken when it was captured. */
class MicFrame<T> internal constructor(val pcm: ShortArray, val mark: T, internal val seats: SeatLevels?) {
    constructor(pcm: ShortArray, mark: T) : this(pcm, mark, null)
}
