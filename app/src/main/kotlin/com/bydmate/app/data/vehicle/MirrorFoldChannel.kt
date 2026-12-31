package com.bydmate.app.data.vehicle

import android.util.Log
import com.bydmate.app.data.autoservice.SentinelDecoder
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Raw value of the mirror state fid, sentinels kept. Null means the read did not complete. */
fun interface MirrorReader {
    suspend fun read(fid: Int): Int?
}

/**
 * Door mirrors fold (1) and open (2), measured on a Sealion 06 (DiLink 5.0) 2026-12-30: the state
 * follows about 0.7 s after the write. The command is a request that has to be taken back, so 0
 * goes out [RELEASE_DELAY_MS] later. The state tells whether anything can and did happen:
 *  - state read failed or is a sentinel → UNREACHABLE, nothing written
 *  - already at the target             → OK "already", nothing written
 *  - fold only: speed must be 0 at the send; unknown speed holds it → BLOCKED
 *  - state read back up to [READBACK_ATTEMPTS] times: target → OK, still at the opposite → NO_EFFECT,
 *    anything else → UNCONFIRMED
 *  - TRANSIENT write (no answer): the release still goes out, then the same read back: target → OK,
 *    otherwise UNREACHABLE.
 * Commands run one at a time under [mutex].
 */
class MirrorFoldChannel(
    private val writer: GuardedWriter,
    private val reader: MirrorReader,
) {
    enum class Result { OK, BLOCKED, NO_EFFECT, UNREACHABLE, UNCONFIRMED }

    /** [verdict] ends the log line; [written] says whether the command was sent; [state] is the last state read. */
    data class Outcome(val result: Result, val verdict: String, val written: Boolean, val state: Int?)

    private val mutex = Mutex()

    suspend fun actuate(fold: Boolean): Outcome = mutex.withLock { run(fold) }

    private suspend fun run(fold: Boolean): Outcome {
        val want = if (fold) STATE_FOLDED else STATE_OPEN
        val before = read()
        val head = "Mirrors: want=$want before=${render(before)}"
        if (before == null || SentinelDecoder.decodeInt(before) == null) {
            return finish(head, Outcome(Result.UNREACHABLE, "state unreadable", false, before))
        }
        if (before == want) return finish(head, Outcome(Result.OK, "already", false, before))

        var held = false
        val status = writer.write(if (fold) "mirrors_fold" else "mirrors_unfold", want) { locked ->
            (!fold || lockedGuardSpeedKmh(locked) == 0).also { held = !it }
        }
        if (held) return finish(head, Outcome(Result.BLOCKED, "blocked by speed", false, before))
        delay(RELEASE_DELAY_MS)
        val released = writer.write("mirrors_release", RELEASE) { true }

        val after = readBack(want)
        val outcome = when {
            after == want -> Outcome(Result.OK, "OK", true, after)
            status == WriteOutcome.TRANSIENT -> Outcome(Result.UNREACHABLE, "unreachable", false, after)
            after == before -> Outcome(Result.NO_EFFECT, "no effect", true, after)
            else -> Outcome(Result.UNCONFIRMED, "unconfirmed read=${render(after)}", true, after)
        }
        return finish("$head status=$status release=$released after=${render(after)}", outcome)
    }

    private suspend fun readBack(want: Int): Int? {
        var last: Int? = null
        repeat(READBACK_ATTEMPTS) {
            delay(READBACK_DELAY_MS)
            last = read()
            if (last == want) return last
        }
        return last
    }

    private fun finish(head: String, outcome: Outcome): Outcome {
        Log.i(TAG, "$head -> ${outcome.verdict}")
        return outcome
    }

    private suspend fun read(): Int? =
        readGuarded({ Log.w(TAG, "Mirrors: read failed: ${it.message}") }) { reader.read(WriteAllowlist.MIRROR_STATE_FID) }

    private companion object {
        const val TAG = "MirrorFoldChannel"
        const val STATE_FOLDED = 1
        const val STATE_OPEN = 2
        const val RELEASE = 0
        const val RELEASE_DELAY_MS = 350L
        const val READBACK_ATTEMPTS = 8
        const val READBACK_DELAY_MS = 500L
    }
}
