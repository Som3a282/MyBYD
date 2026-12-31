package com.bydmate.app.voice

import com.bydmate.app.data.remote.DiParsData
import com.bydmate.app.voice.Comfort.Feeling
import com.bydmate.app.voice.Comfort.SeatAnswer
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ComfortTest {
    @Test fun `hot and cold in both languages`() {
        listOf("I'm hot.", "It's too hot in here", "it is so hot", "I'm boiling", "أنا حران", "أنا حرانة أوي", "الجو حر", "الدنيا حر جدا", "حر أوي", "العربية سخنة")
            .forEach { assertEquals(it, Feeling.HOT, Comfort.feeling(it)) }
        listOf("I'm cold", "it's freezing", "it's a bit cold", "أنا بردان", "أنا سقعانة", "الجو برد أوي", "الدنيا ساقعة", "سقعان")
            .forEach { assertEquals(it, Feeling.COLD, Comfort.feeling(it)) }
        listOf("it's cold outside", "is it hot", "cool my seat", "برد الكرسي", "the coffee is hot", "الأكل سخن", "it's not hot", "كان الجو حر امبارح")
            .forEach { assertNull(it, Comfort.feeling(it)) }
    }

    @Test fun `one number answers, a sentence with a number does not`() {
        mapOf("22" to 22, "twenty two" to 22, "Twenty-two degrees, please." to 22, "set it to 24" to 24, "اتنين وعشرين" to 22, "٢٢" to 22,
            "خليها عشرين" to 20, "على تمنتاشر درجة" to 18, "99" to 99).forEach { (said, n) -> assertEquals(said, n, Comfort.number(said)) }
        listOf("open the window 20 percent", "a number from 16 to 33", "make it cooler", "he is twenty years old").forEach { assertNull(it, Comfort.number(it)) }
    }

    @Test fun `the seat answer follows the feeling unless heating or cooling was named`() {
        assertEquals(SeatAnswer.COOL, Comfort.seatAnswer("yes", Feeling.HOT))
        assertEquals(SeatAnswer.HEAT, Comfort.seatAnswer("أيوه", Feeling.COLD))
        assertEquals(SeatAnswer.HEAT, Comfort.seatAnswer("heating", Feeling.HOT))
        assertEquals(SeatAnswer.COOL, Comfort.seatAnswer("تبريد", Feeling.COLD))
        assertEquals(SeatAnswer.NONE, Comfort.seatAnswer("لا شكرا", Feeling.HOT))
        assertNull(Comfort.seatAnswer("open the window", Feeling.HOT))
        assertNull(Comfort.seatAnswer(Comfort.askSeat(Feeling.HOT, VoiceLanguage.EN), Feeling.HOT))
    }

    @Test fun `setting a temperature turns the air on only when it is off`() {
        fun car(status: Int?) = mockk<DiParsData> { every { acStatus } returns status }
        assertEquals(listOf("自动空调", "设置温度24"), Comfort.withAcOn(listOf("设置温度24"), car(0)))
        listOf(car(1), car(null), null).forEach { assertEquals(listOf("设置温度24"), Comfort.withAcOn(listOf("设置温度24"), it)) }
        assertEquals(listOf("关闭空调"), Comfort.withAcOn(listOf("关闭空调"), car(0)))
    }

    @Test fun `every command exists`() {
        for (answer in listOf(SeatAnswer.HEAT, SeatAnswer.COOL)) for (seat in listOf(SpeakerSeat.DRIVER, SpeakerSeat.PASSENGER)) {
            assertEquals(true, Comfort.seatCommand(answer, seat) != null)
        }
        assertEquals(2, Comfort.temperatureCommands(22, acOn = false).size)
        assertEquals(listOf("设置温度22"), Comfort.temperatureCommands(22, acOn = true))
    }
}
