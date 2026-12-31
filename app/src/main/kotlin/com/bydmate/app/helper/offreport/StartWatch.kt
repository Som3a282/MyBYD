package com.bydmate.app.helper.offreport

import android.util.Log

/**
 * Sees the driver start the car while the app is still on its way up: the helper outlives the
 * power-off, the app does not. From the power-on it reads the drive state for [WATCH_MS]; the state
 * dropping and coming back with the brake pressed is the start, the same sign ReadyGreetingLatch
 * waits for in the app. An opened door alone never counts. Reads only, writes nothing.
 */
internal object StartWatch {
    private const val TAG = "StartWatch"
    private const val STATE_DEV = 1023
    private const val STATE_FID = 315621408
    private const val BRAKE_DEV = 1013
    private const val BRAKE_FID = 874512400
    private const val READY = 2
    const val STEP_MS = 250L
    const val WATCH_MS = 180_000L
    const val BRAKE_SEEN_MS = 5_000L

    /** When the start was seen, on the clock that runs on through sleep; 0 = not since the last power-off. */
    @Volatile var startedAtMs = 0L
        private set
    @Volatile private var run = 0
    private var brakeAtMs: Long? = null
    private var dropped = false

    fun onPowerOff() {
        run++
        startedAtMs = 0L
    }

    /** On the vendor listener thread: only hands the work on. */
    fun onPowerOn() {
        startedAtMs = 0L
        val mine = ++run
        OffReport.schedule(0L, Runnable {
            brakeAtMs = null
            dropped = false
            step(mine, OffReport.monoClock() + WATCH_MS)
        })
    }

    private fun step(mine: Int, deadline: Long) {
        val now = OffReport.monoClock()
        if (mine != run || now > deadline) return
        val state = runCatching { OffReport.reader(STATE_DEV, STATE_FID) }.getOrNull()
        val brake = runCatching { OffReport.reader(BRAKE_DEV, BRAKE_FID) }.getOrNull()
        if ((brake ?: 0) > 0) brakeAtMs = now
        when {
            state == null -> Unit
            state != READY -> if (brakeAtMs?.let { now - it <= BRAKE_SEEN_MS } == true) dropped = true
            dropped -> {
                startedAtMs = now
                Log.i(TAG, "start seen")
                return
            }
        }
        OffReport.schedule(STEP_MS, Runnable { step(mine, deadline) })
    }

    internal fun resetForTest() {
        run++
        startedAtMs = 0L
        brakeAtMs = null
        dropped = false
    }
}
