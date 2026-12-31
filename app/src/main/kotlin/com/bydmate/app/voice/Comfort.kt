package com.bydmate.app.voice

import com.bydmate.app.agent.AgentCommandCatalog
import com.bydmate.app.data.remote.DiParsData

/** "I'm hot": which temperature, then the seat. The questions, and what counts as an answer. Pure. */
@Suppress("TooManyFunctions") // one small function per question and answer
internal object Comfort {
    enum class Feeling { HOT, COLD }

    /** Seat [HEAT] or [COOL] at the middle level, or [NONE]. */
    enum class SeatAnswer { HEAT, COOL, NONE }

    /** What an answer to our question came to. */
    sealed interface Reply {
        data class Degrees(val degrees: Int) : Reply
        data class Seat(val answer: SeatAnswer) : Reply
        data object NoTemperature : Reply

        /** "Yes", or a number the car does not have: ask for the number again. */
        data object Unclear : Reply
    }

    private const val MIN_TEMP = 16
    private const val MAX_TEMP = 33
    private const val SEAT_ANSWER_WORDS = 4
    private const val SEAT_LEVEL = "2"
    private const val SET_TEMP = "设置温度"

    private const val VERY = "( so| too| very| really| getting| a bit| a little)*"
    private val EN_HOT = Regex("(im|i am|i feel|im feeling|its|it is|it feels)$VERY (hot|boiling|warm)( in here| inside| here| in the car)?|im sweating|too hot")
    private val EN_COLD = Regex("(im|i am|i feel|im feeling|its|it is|it feels)$VERY (cold|freezing|chilly)( in here| inside| here| in the car)?|too cold")

    private const val AR_VERY = "( اوي| جدا| قوي| خالص| شويه| موت| هنا| جوه)*"
    private const val AR_WHO = "(انا |احنا |نا )?(حاسس ب|حاسه ب|حاسس بال|اشعر ب|اشعر بال)?( )?"
    private val AR_HOT = Regex("$AR_WHO(حران|حرانه|حرانين|حر|الحر|حراره)$AR_VERY|((ال)?(جو|دنيا|عربيه|عربية)) (حر|سخن|سخنه|حاره|حار)$AR_VERY")
    private val AR_COLD =
        Regex("$AR_WHO(بردان|بردانه|بردانين|سقعان|سقعانه|سقعانين|برد|البرد|سقعه)$AR_VERY|((ال)?(جو|دنيا|عربيه)) (برد|ساقع|ساقعه|سقعه|بارد|بارده)$AR_VERY")

    fun feeling(text: String): Feeling? {
        val said = MeaningText.normalize(text)
        return when {
            EN_HOT.matches(said) || AR_HOT.matches(said) -> Feeling.HOT
            EN_COLD.matches(said) || AR_COLD.matches(said) -> Feeling.COLD
            else -> null
        }
    }

    // Words around the number in an answer; anything else makes it a phrase of its own.
    private val AROUND = setOf(
        "degrees", "degree", "celsius", "set", "it", "to", "at", "on", "make", "put", "ac", "temperature", "lets", "say", "maybe", "yes", "i", "want",
        "درجه", "درجات", "علي", "خليه", "خليها", "خلي", "حط", "حطه", "حطها", "ظبط", "ظبطه", "تكييف", "حراره", "ايوه", "عايز", "عايزه", "يعني", "ل",
    )

    /** The one number said in [text], or null when it is no answer to "which temperature". */
    fun number(text: String): Int? = listOf(VoiceLangPack.EN, VoiceLangPack.AR).firstNotNullOfOrNull { pack ->
        val words = pack.words(text)
        val numbers = words.mapNotNull(VoiceNormalizer::number)
        numbers.singleOrNull()?.takeIf { words.all { it in AROUND || VoiceNormalizer.number(it) != null } }
    }

    /** [text] as an answer to the seat question ([seatNext]) or the temperature one; null for any other phrase. */
    fun read(text: String, feeling: Feeling, seatNext: Boolean): Reply? {
        if (seatNext) return seatAnswer(text, feeling)?.let { Reply.Seat(it) }
        val degrees = number(text)
        return when {
            degrees != null -> if (degrees in MIN_TEMP..MAX_TEMP) Reply.Degrees(degrees) else Reply.Unclear
            else -> YesNo.read(text)?.let { yes -> if (yes) Reply.Unclear else Reply.NoTemperature }
        }
    }

    private val HEAT = Regex("(^| )(heat|heating|heated|warm|تدفيه|تدفئه|دفي|سخن|تسخين)( |$)")
    private val COOL = Regex("(^| )(cool|cooling|ventilation|تبريد|تهويه|برد|هوي)( |$)")

    fun seatAnswer(text: String, feeling: Feeling): SeatAnswer? {
        val said = MeaningText.normalize(text)
        return when (YesNo.read(text)) {
            true -> if (feeling == Feeling.HOT) SeatAnswer.COOL else SeatAnswer.HEAT
            false -> SeatAnswer.NONE
            null -> when {
                said.split(' ').size > SEAT_ANSWER_WORDS || MeaningText.forbids(said) || MeaningText.isDoubtful(said) -> null
                HEAT.containsMatchIn(said) -> SeatAnswer.HEAT
                COOL.containsMatchIn(said) -> SeatAnswer.COOL
                else -> null
            }
        }
    }

    /** The seat command for whoever sits in [seat]; the rear seats have none. */
    fun seatCommand(answer: SeatAnswer, seat: SpeakerSeat): String? {
        if (!seat.isFront || answer == SeatAnswer.NONE) return null
        val what = if (answer == SeatAnswer.HEAT) "seat_heat" else "seat_vent"
        return AgentCommandCatalog.resolve("${what}_${seat.name.lowercase(java.util.Locale.ROOT)}_$SEAT_LEVEL", null)
    }

    /** [acOn]: the air conditioning already runs. */
    fun temperatureCommands(degrees: Int, acOn: Boolean): List<String> = listOfNotNull(
        if (acOn) null else AgentCommandCatalog.resolve("ac_on", null),
        AgentCommandCatalog.resolve("ac_set_temp", degrees),
    )

    /** A temperature means nothing while the air conditioning is off: then it is turned on first. */
    fun withAcOn(commands: List<String>, car: DiParsData?): List<String> {
        val on = AgentCommandCatalog.resolve("ac_on", null) ?: return commands
        val needed = car?.acStatus == 0 && on !in commands && commands.any { it.startsWith(SET_TEMP) }
        return if (needed) listOf(on) + commands else commands
    }

    fun askTemperature(language: VoiceLanguage): String =
        if (language == VoiceLanguage.AR) "أظبط التكييف على كام درجة؟" else "What temperature should I set?"

    fun askAgain(language: VoiceLanguage): String =
        if (language == VoiceLanguage.AR) "قول رقم من ستاشر لتلاتة وتلاتين." else "Say a number from 16 to 33."

    fun askSeat(feeling: Feeling, language: VoiceLanguage): String = when {
        language == VoiceLanguage.AR -> if (feeling == Feeling.HOT) "تحب أشغل تبريد الكرسي كمان؟" else "تحب أشغل تدفئة الكرسي كمان؟"
        feeling == Feeling.HOT -> "Do you want seat cooling too?"
        else -> "Do you want seat heating too?"
    }

    fun degreesSet(degrees: Int, language: VoiceLanguage): String =
        if (language == VoiceLanguage.AR) "$degrees درجة." else "$degrees degrees."

    /** Everything said here whose words are known ahead of time. */
    fun phrases(language: VoiceLanguage): List<String> =
        listOf(askTemperature(language), askAgain(language)) + Feeling.entries.map { askSeat(it, language) }
}
