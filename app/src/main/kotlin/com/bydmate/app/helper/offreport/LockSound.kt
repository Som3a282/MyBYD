package com.bydmate.app.helper.offreport

/**
 * The sounds the car can make outside once it is locked: short runs of notes made here, the car's
 * own brand sound ([CarSound]), or a sentence the app has spoken into samples. [code] travels to the helper and into the settings: never renumber.
 */
enum class LockSound(val code: Int, internal val notes: List<Note>, internal val bell: Boolean = false) {
    TWO_TONE(0, listOf(Note(1175.0, 250), Note(880.0, 250), Note(1175.0, 250), Note(880.0, 250))),
    BELL(1, listOf(Note(1319.0, 260), Note(1047.0, 700)), bell = true),
    RISING(2, listOf(Note(784.0, 140), Note(988.0, 140), Note(1175.0, 140), Note(1568.0, 600)), bell = true),
    FALLING(3, listOf(Note(1568.0, 140), Note(1175.0, 140), Note(988.0, 140), Note(784.0, 600)), bell = true),
    DOUBLE_BEEP(4, listOf(Note(1760.0, 110), Note(0.0, 90), Note(1760.0, 110))),
    CAR_BRAND(5, emptyList()),
    PHRASE(6, emptyList()),
    ;

    /** [hz] 0 is a pause. */
    internal class Note(val hz: Double, val ms: Int)

    companion object {
        fun of(code: Int?): LockSound = entries.firstOrNull { it.code == code } ?: TWO_TONE
    }
}
