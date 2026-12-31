package com.bydmate.app.helper.offreport

import android.util.Log

/**
 * Daemon side of the locked sound: armed by the app with the driver door's lock address, it shares
 * [OffReport]'s power-off listener. After a power-off it waits up to [WAIT_MS] for the doors to
 * report locked, then plays [OutsideChime] once. The app is gone by then: quickboot stops it about
 * a second after the power-off, which on this car arrives together with the lock.
 */
internal object OffLockChime {
    private const val TAG = "OffLockChime"
    const val CHECK_MS = 400L
    const val WAIT_MS = 60_000L
    private const val TX_GET_INT = 5
    private const val LOCKED = 2

    private class Armed(val lockDev: Int, val lockFid: Int, val sound: LockSound, val phrase: ByteArray?)

    @Volatile private var armed: Armed? = null

    fun arm(lockDev: Int, lockFid: Int, sound: LockSound = LockSound.TWO_TONE, phrase: ByteArray? = null) {
        armed = Armed(lockDev, lockFid, sound, phrase)
        OffReport.listen()
    }

    fun disarm() {
        armed = null
    }

    /** Called on the vendor listener thread when the power-off fires: must not block. */
    fun onPowerOff() {
        // One arm, one power-off: the app arms again on its next run.
        val target = armed ?: return
        armed = null
        waitForLock(target, deadline = OffReport.monoClock() + WAIT_MS)
    }

    /** One read per run, so the shared worker thread stays free for the other power-off jobs. */
    private fun waitForLock(target: Armed, deadline: Long) {
        OffReport.schedule(CHECK_MS, Runnable {
            val (powerDev, powerFid) = OffReport.POWER_FIDS.first()
            val power = runCatching { OffReport.reader(powerDev, powerFid) }.getOrNull() ?: 0
            val lock = runCatching { OffWiper.reader(TX_GET_INT, target.lockDev, target.lockFid) }.getOrNull()
            when {
                // Not told by a new arm: the app can still send one in its last second.
                power > 0 -> Log.i(TAG, "lockchime: car is back on, dropped")
                // By the clock, which runs on while the unit sleeps: no chime at a wake-up hours later.
                OffReport.monoClock() > deadline -> Log.i(TAG, "lockchime: not locked in time, lock=$lock")
                lock == LOCKED -> runCatching { OutsideChime.play(target.sound, target.phrase) }
                    .onSuccess { Log.i(TAG, "lockchime: locked, played=$it") }
                    .onFailure { Log.w(TAG, "lockchime: failed: ${it.javaClass.simpleName}") }
                else -> waitForLock(target, deadline)
            }
        })
    }

    internal fun resetForTest() {
        armed = null
    }
}
