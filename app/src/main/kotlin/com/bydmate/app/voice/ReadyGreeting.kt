package com.bydmate.app.voice

import kotlin.math.abs

/** What the greeting needs from one reading of the car. */
internal class StartReading(val power: Int?, val speedKmh: Int? = 0, val gear: Int? = null, val brake: Int? = null)

/**
 * Says once per start that the car is ready to drive. [POWER_READY] alone is not enough: this car
 * reports it as soon as the driver's door opens. Pressing the brake to start makes it drop for
 * 0.5 to 2 s and come back (measured three times), so that drop, or a gear other than P, is the start.
 * A new start is waited for after [OFF_CONFIRM_MS] of a reported off state, a gap in the readings
 * longer than [GAP_MS] (the head unit slept or was cut off), or a start of the head unit. Pure.
 */
internal class ReadyGreetingLatch(private var lastReadyAtMs: Long, private var lastWelcomeAtMs: Long = 0L) {
    private var offSinceMs: Long? = null
    private var lastNotReadyAtMs: Long? = null
    private var lastBrakeAtMs: Long? = null
    private var brakeDrop = false
    private var carStartAtMs: Long? = null
    private var lastDataAtMs = 0L

    /** The car is awake or will be, and nobody has started it yet. */
    var waiting = false
        private set

    /** True when the greeting is due on this sample. */
    fun onSample(nowMs: Long, reading: StartReading): Boolean {
        if ((reading.brake ?: 0) > 0) lastBrakeAtMs = nowMs
        val power = reading.power ?: return false
        lastDataAtMs = nowMs
        if (power != POWER_READY) {
            onNotReady(nowMs)
            return false
        }
        onReady(nowMs)
        val rolling = (reading.speedKmh ?: 0) != 0
        val inGear = reading.gear != null && reading.gear != GEAR_PARK
        val started = brakeDrop || inGear || rolling
        brakeDrop = false
        if (!waiting || !started) return false
        waiting = false
        // Already rolling is fine when the start itself was seen: a driver is often on the way before
        // the first reading of it. Otherwise the app only restarted on the road.
        return !rolling || listOfNotNull(lastNotReadyAtMs, carStartAtMs).any { nowMs - it in 0..START_SEEN_MS }
    }

    private fun onNotReady(nowMs: Long) {
        lastNotReadyAtMs = nowMs
        if (lastBrakeAtMs?.let { nowMs - it <= BRAKE_SEEN_MS } == true) brakeDrop = true
        val since = offSinceMs ?: nowMs.also { offSinceMs = it }
        if (nowMs - since >= OFF_CONFIRM_MS) waiting = true
    }

    private fun onReady(nowMs: Long) {
        // Off is polled slowly: the car can be back before a second off reading.
        val offFor = offSinceMs?.let { nowMs - it } ?: 0L
        offSinceMs = null
        if (offFor >= OFF_CONFIRM_MS || abs(nowMs - lastReadyAtMs) > GAP_MS) waiting = true
        lastReadyAtMs = nowMs
    }

    /**
     * The head unit itself started: the car was really off, however short a time ago it was last ready.
     * Switched off and on again from the seat it stays silent: the start is over before the app is back, and
     * the car reports nothing that tells it from an opened door (176 signals compared; the owner is fine with it).
     */
    fun onCarStart(nowMs: Long? = null) {
        waiting = true
        carStartAtMs = nowMs
    }

    /**
     * What the helper saw while the app was not up, on the clock since boot: true = greet now, false =
     * this start is settled, null = no start yet. The car sends two boot events for one start, so a start
     * greeted already ends the wait of the second. A [greetedAtMs] from before a reboot counts as none.
     */
    fun onHelperStart(startedAtMs: Long, greetedAtMs: Long, nowMs: Long): Boolean? {
        if (startedAtMs <= 0L) return null
        val greeted = greetedAtMs in startedAtMs..nowMs
        if (!greeted && nowMs - startedAtMs > START_FRESH_MS) return null
        return (waiting && !greeted).also { waiting = false }
    }

    /** True when the app or the screen started, the car still says nothing, and nobody was welcomed lately. */
    fun welcomeDue(nowMs: Long): Boolean {
        if (abs(nowMs - lastDataAtMs) <= GAP_MS || abs(nowMs - lastWelcomeAtMs) <= WELCOME_GAP_MS || abs(nowMs - lastReadyAtMs) <= GAP_MS) return false
        lastWelcomeAtMs = nowMs
        return true
    }

    companion object {
        /** DiParsData.powerState: 0 off, 1 on, 2 awake or drive-ready. */
        const val POWER_READY = 2
        const val GEAR_PARK = 1
        const val BRAKE_SEEN_MS = 5_000L
        const val OFF_CONFIRM_MS = 10_000L
        const val GAP_MS = 60_000L
        const val START_SEEN_MS = 45_000L
        const val START_FRESH_MS = 90_000L
        const val WELCOME_GAP_MS = 600_000L
        const val KEY_ENABLED = "ready_greeting"
        const val KEY_TEXT = "ready_greeting_text"
        const val KEY_LAST_READY = "ready_greeting_last_ready_ms"
        const val KEY_LAST_WELCOME = "ready_greeting_last_welcome_ms"
    }
}

/** The spoken words, in the assistant's voice language (its voice cannot read another script). */
internal object ReadyGreetingText {
    fun ready(language: VoiceLanguage, custom: String?): String =
        custom?.trim()?.takeIf { it.isNotEmpty() } ?: when (language) {
            VoiceLanguage.AR -> "السيارة جاهزة للقيادة"
            VoiceLanguage.RU -> "Машина готова к поездке"
            VoiceLanguage.ES -> "El coche está listo para conducir"
            else -> "Your car is ready to drive"
        }

    fun welcome(language: VoiceLanguage): String = when (language) {
        VoiceLanguage.AR -> "أهلا بك"
        VoiceLanguage.RU -> "Добро пожаловать"
        VoiceLanguage.ES -> "Bienvenido"
        else -> "Welcome"
    }
}
