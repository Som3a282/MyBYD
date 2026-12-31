package com.bydmate.app.voice

/**
 * After "Didn't get that" people say it again, or say it another way. That is for the assistant, unlike
 * the talk that may follow. A second try repeats words of the first one or starts like a command. Pure.
 */
internal class SecondTry {
    private var missed: Set<String> = emptySet()
    private var untilMs = 0L
    private var count = 0

    fun missed(readings: List<String>, nowMs: Long) {
        missed = readings.flatMap(::sounds).toSet()
        untilMs = nowMs + WITHIN_MS
        count++
    }

    fun understood() {
        missed = emptySet()
        count = 0
    }

    fun isOne(text: String, nowMs: Long, startsCommand: (String) -> Boolean): Boolean {
        if (count !in 1 until MAX_MISSES || nowMs > untilMs) return false
        val words = sounds(text)
        val again = words.isNotEmpty() && words.count { it in missed } * 2 >= words.size
        return again || startsCommand(text)
    }

    private fun sounds(text: String): List<String> =
        text.split(' ').map(SoundKey::of).filter { it.length >= MIN_SOUNDS }

    private companion object {
        const val WITHIN_MS = 25_000L
        const val MAX_MISSES = 4
        const val MIN_SOUNDS = 2
    }
}
