package com.bydmate.app.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/** Loudness recorded in the owner's Sealion 06 EV on 2026-12-29 (driver, passenger, rear left, rear right). */
class SeatTrackerTest {

    private fun f(vararg rms: Int) = SeatLevels(FloatArray(rms.size) { rms[it].toFloat() })

    private val spoken = mapOf(
        SpeakerSeat.DRIVER to listOf(
            f(711, 404, 291, 215),
            f(876, 495, 289, 211),
            f(753, 345, 291, 279),
            f(594, 276, 228, 232),
            f(291, 83, 128, 87),
            f(159, 46, 69, 50),
            f(9, 7, 8, 9),
            f(24, 10, 11, 7),
            f(882, 418, 393, 338),
            f(736, 370, 318, 264),
            f(651, 252, 277, 239),
            f(502, 233, 198, 207),
            f(358, 116, 161, 103),
            f(80, 29, 38, 30),
            f(13, 11, 16, 10),
            f(10, 8, 8, 7),
            f(762, 358, 346, 304),
            f(631, 381, 264, 203),
            f(608, 215, 262, 222),
            f(613, 268, 246, 245),
            f(310, 140, 121, 122),
            f(288, 149, 102, 118),
        ),
        SpeakerSeat.PASSENGER to listOf(
            f(292, 833, 245, 275),
            f(392, 629, 179, 250),
            f(317, 661, 236, 307),
            f(255, 526, 184, 250),
            f(91, 306, 85, 142),
            f(59, 202, 52, 100),
            f(6, 6, 6, 6),
            f(5, 5, 4, 4),
            f(317, 847, 235, 427),
            f(288, 541, 165, 236),
            f(219, 564, 209, 257),
            f(296, 602, 213, 284),
            f(78, 241, 70, 112),
            f(60, 204, 51, 96),
            f(6, 8, 6, 6),
            f(5, 6, 4, 4),
            f(15, 58, 11, 18),
            f(341, 945, 270, 462),
            f(356, 684, 211, 303),
            f(237, 587, 223, 269),
            f(257, 528, 193, 256),
            f(70, 231, 62, 108),
            f(47, 167, 43, 78),
        ),
        SpeakerSeat.REAR_LEFT to listOf(
            f(233, 299, 832, 393),
            f(338, 297, 1119, 506),
            f(313, 321, 778, 313),
            f(213, 224, 568, 232),
            f(174, 131, 336, 178),
            f(77, 63, 134, 81),
            f(20, 19, 10, 7),
            f(32, 27, 26, 14),
            f(228, 332, 940, 394),
            f(303, 292, 902, 411),
            f(269, 271, 653, 268),
            f(221, 227, 580, 239),
            f(147, 126, 328, 162),
            f(86, 71, 141, 89),
            f(15, 15, 14, 9),
            f(13, 9, 14, 11),
            f(259, 316, 1028, 483),
            f(305, 277, 961, 528),
            f(288, 284, 741, 329),
            f(268, 258, 632, 251),
            f(132, 132, 378, 172),
            f(162, 122, 297, 151),
        ),
        SpeakerSeat.REAR_RIGHT to listOf(
            f(339, 295, 581, 1387),
            f(224, 338, 366, 1299),
            f(367, 449, 363, 1403),
            f(320, 448, 340, 1198),
            f(105, 173, 128, 424),
            f(86, 144, 118, 347),
            f(7, 8, 7, 11),
            f(83, 97, 128, 420),
            f(333, 444, 576, 1640),
            f(382, 432, 368, 1466),
            f(321, 435, 274, 1194),
            f(147, 220, 184, 555),
            f(114, 185, 143, 444),
            f(10, 11, 12, 33),
            f(8, 8, 9, 12),
            f(6, 7, 6, 9),
            f(501, 468, 866, 2215),
            f(246, 367, 352, 1401),
            f(348, 430, 288, 1244),
            f(268, 376, 253, 952),
            f(117, 190, 134, 439),
        ),
    )

    /** Doors closing, people moving, talk outside the car: 109..117 s of the same recording. */
    private val cabinNoise = listOf(
            f(334, 357, 350, 353),
            f(68, 72, 78, 76),
            f(40, 40, 50, 43),
            f(182, 192, 182, 193),
            f(1935, 2110, 1706, 1970),
            f(269, 271, 260, 251),
            f(165, 166, 162, 166),
            f(956, 1159, 2416, 1635),
            f(92, 81, 84, 122),
            f(66, 72, 59, 67),
            f(91, 97, 65, 85),
            f(53, 145, 161, 143),
            f(181, 263, 173, 206),
            f(191, 288, 220, 211),
            f(118, 197, 133, 125),
            f(118, 138, 100, 125),
            f(148, 163, 135, 173),
            f(222, 250, 173, 237),
            f(159, 187, 164, 181),
            f(146, 199, 186, 198),
            f(103, 129, 122, 139),
            f(74, 92, 74, 94),
            f(97, 98, 127, 99),
            f(55, 61, 48, 60),
            f(29, 41, 45, 47),
            f(64, 76, 68, 76),
            f(60, 68, 65, 70),
            f(44, 49, 46, 47),
            f(39, 46, 37, 44),
            f(34, 36, 45, 39),
            f(99, 127, 68, 98),
            f(120, 158, 103, 149),
            f(84, 89, 87, 91),
            f(30, 32, 32, 35),
            f(3980, 4273, 3708, 4038),
            f(5088, 5530, 4144, 4765),
            f(454, 440, 362, 376),
            f(108, 124, 72, 86),
            f(109, 80, 58, 57),
            f(74, 64, 41, 45),
            f(22, 18, 14, 12),
            f(377, 431, 458, 398),
            f(526, 574, 543, 590),
            f(162, 188, 192, 196),
            f(62, 75, 81, 85),
            f(121, 99, 75, 75),
    )

    private fun verdict(frames: List<SeatLevels>): SpeakerSeat? = SeatTracker().run {
        frames.take(3).forEach(::onFrame)
        onSpeechStart()
        frames.drop(3).forEach(::onFrame)
        onUtterance().seat
    }

    @Test fun `every recorded seat is recognised`() =
        spoken.forEach { (seat, frames) -> assertEquals(seat, verdict(frames)) }

    /** A window over a pause may stay undecided (the assistant then asks), but is never wrong. */
    @Test fun `any second of speech is the right seat or undecided`() {
        val verdicts = spoken.flatMap { (seat, frames) -> frames.windowed(6).map { seat to verdict(it) } }
        verdicts.forEach { (seat, got) -> if (got != null) assertEquals(seat, got) }
        assertTrue(verdicts.count { it.second != null } >= verdicts.size * 0.9)
    }

    @Test fun `door slams and cabin noise decide nothing`() = assertNull(verdict(cabinNoise))

    @Test fun `a door slam inside a phrase does not change the seat`() {
        val slam = f(4257, 5016, 5571, 5628)
        spoken.forEach { (seat, frames) ->
            assertEquals(seat, verdict(frames.take(6) + slam + frames.drop(6)))
        }
    }

    @Test fun `two people at once are not guessed`() {
        val mixed = spoken.getValue(SpeakerSeat.DRIVER).zip(spoken.getValue(SpeakerSeat.REAR_RIGHT)).flatMap { listOf(it.first, it.second) }
        assertNull(verdict(mixed))
    }

    @Test fun `the next phrase starts clean`() = SeatTracker().run {
        onSpeechStart()
        spoken.getValue(SpeakerSeat.DRIVER).forEach(::onFrame)
        assertEquals(SpeakerSeat.DRIVER, current())
        assertEquals(SpeakerSeat.DRIVER, onUtterance().seat)
        assertNull(current())
        onSpeechStart()
        spoken.getValue(SpeakerSeat.PASSENGER).forEach(::onFrame)
        assertEquals(SpeakerSeat.PASSENGER, onUtterance().seat)
    }

    @Test fun `without seat microphones the seat is unknown`() = SeatTracker().run {
        onFrame(null)
        onSpeechStart()
        onFrame(null)
        assertNull(onUtterance().seat)
    }

    // --- Splitting the six channels ---

    private fun pcm(levels: Map<Int, Int>, frames: Int = 1600) = ShortArray(frames * SeatMicSplitter.CHANNELS) { i ->
        val amp = levels[i % SeatMicSplitter.CHANNELS] ?: 1
        (amp * sin(2 * PI * (i / SeatMicSplitter.CHANNELS) / 40)).toInt().toShort()
    }

    private fun ShortArray.peak() = maxOf { abs(it.toInt()) }

    @Test fun `the recogniser follows a clear speaker and ignores one loud frame`() {
        val splitter = SeatMicSplitter()
        val driver = pcm(mapOf(0 to 1000, 1 to 400, 4 to 410, 5 to 420))
        val rear = pcm(mapOf(0 to 401, 1 to 402, 4 to 403, 5 to 1500))
        fun hear(p: ShortArray) = splitter.split(p, p.size)
        assertEquals(1000, hear(driver).first.peak())
        assertEquals("one frame does not switch", 401, hear(rear).first.peak())
        assertEquals(1500, hear(rear).first.peak())
        assertEquals(SpeakerSeat.REAR_RIGHT, hear(rear).second.loudest)
        assertEquals(1600, hear(rear).first.size)
    }

    @Test fun `an incomplete last frame is dropped`() {
        val p = pcm(mapOf(0 to 1000))
        assertEquals(1599, SeatMicSplitter().split(p, p.size - 2).first.size)
    }
}
