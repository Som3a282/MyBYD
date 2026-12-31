package com.bydmate.app.voice

import com.bydmate.app.agent.AgentCommandCatalog
import com.bydmate.app.data.remote.DiParsData

/** What to do about a phrase only the meaning model could read. */
internal sealed interface MeaningPlan {
    data class Act(val label: String) : MeaningPlan
    data class Ask(val label: String) : MeaningPlan

    /** A question or talk for the assistant, which needs the internet agent. */
    data object Chat : MeaningPlan

    /** People talking to each other. */
    data object NotForUs : MeaningPlan
    data object Unknown : MeaningPlan
}

/** Turns the model's guess into a careful plan, and words it. Pure. */
internal object Meaning {
    // Measured on 144 phrases the model never saw: at this mark no talk between people moved anything.
    private const val SURE = 0.65f
    private const val WORTH_ASKING = 0.25f
    private const val SURE_IT_IS_TALK = 0.5f

    private val ALWAYS_ASK =
        setOf("trunk_open", "trunk_close", "doors_lock", "doors_unlock", "mode_eco", "mode_sport", "mode_normal")

    /** [readings]: the phrase as each language's recognizer wrote it, with the model's guess. */
    fun plan(readings: List<Pair<String, MeaningGuess>>): MeaningPlan {
        val texts = readings.map { MeaningText.normalize(it.first) }
        val best = readings.map { it.second }.maxByOrNull { it.sure } ?: return MeaningPlan.Unknown
        return when {
            best.label == "ignore" -> if (best.sure >= SURE_IT_IS_TALK) MeaningPlan.NotForUs else MeaningPlan.Unknown
            best.label == "chat" -> if (best.sure >= SURE_IT_IS_TALK) MeaningPlan.Chat else MeaningPlan.Unknown
            texts.any(MeaningText::forbids) || best.sure < WORTH_ASKING -> MeaningPlan.Unknown
            best.sure < SURE || best.label in ALWAYS_ASK || texts.any(MeaningText::isDoubtful) ||
                disagree(readings, best) -> MeaningPlan.Ask(best.label)
            else -> MeaningPlan.Act(best.label)
        }
    }

    private fun disagree(readings: List<Pair<String, MeaningGuess>>, best: MeaningGuess): Boolean =
        readings.any { (_, guess) -> guess.label != best.label && guess.sure >= WORTH_ASKING }

    fun alwaysAsks(label: String): Boolean = label in ALWAYS_ASK

    fun question(label: String, language: VoiceLanguage): String? =
        QUESTIONS[label]?.let { if (language == VoiceLanguage.AR) it.second else it.first }

    fun noInternetChat(language: VoiceLanguage): String =
        if (language == VoiceLanguage.AR) "مقدرش أرد على ده من غير إنترنت، بس أقدر أساعدك في العربية."
        else "I can't answer that without the internet, but I can help with the car."

    fun leaveIt(language: VoiceLanguage): String =
        if (language == VoiceLanguage.AR) "حاضر، مش هعمل حاجة." else "Okay, I'll leave it."

    /** Everything this object says, to have it spoken ahead of time. */
    fun phrases(language: VoiceLanguage): List<String> =
        labels.mapNotNull { question(it, language) } + okay(language) + leaveIt(language) + noInternetChat(language)

    fun okay(language: VoiceLanguage): String = if (language == VoiceLanguage.AR) "تمام." else "Okay."

    private val QUESTIONS = mapOf(
        "window_open" to ("Should I open your window?" to "أفتح شباكك؟"),
        "window_half" to ("Should I open your window half way?" to "أفتح شباكك لحد النص؟"),
        "window_close" to ("Should I close your window?" to "أقفل شباكك؟"),
        "all_windows_open" to ("Should I open all the windows?" to "أفتح كل الشبابيك؟"),
        "all_windows_close" to ("Should I close all the windows?" to "أقفل كل الشبابيك؟"),
        "ac_on" to ("Should I turn on the air conditioning?" to "أشغل التكييف؟"),
        "ac_off" to ("Should I turn off the air conditioning?" to "أقفل التكييف؟"),
        "cooler" to ("Should I cool it down?" to "أبرد الجو؟"),
        "warmer" to ("Should I warm it up?" to "أدفي الجو؟"),
        "fan_up" to ("Should I turn up the fan?" to "أعلي المروحة؟"),
        "fan_down" to ("Should I turn down the fan?" to "أوطي المروحة؟"),
        "seat_heat_on" to ("Should I heat your seat?" to "أشغل تدفئة كرسيك؟"),
        "seat_heat_off" to ("Should I turn off the seat heating?" to "أقفل تدفئة كرسيك؟"),
        "seat_cool_on" to ("Should I cool your seat?" to "أشغل تهوية كرسيك؟"),
        "seat_cool_off" to ("Should I stop cooling your seat?" to "أقفل تهوية كرسيك؟"),
        "defrost_on" to ("Should I clear the windshield?" to "أشيل البخار من الإزاز؟"),
        "lights_inside_on" to ("Should I turn on the inside light?" to "أنور النور اللي جوه؟"),
        "lights_inside_off" to ("Should I turn off the inside light?" to "أطفي النور اللي جوه؟"),
        "sunshade_open" to ("Should I open the sunshade?" to "أفتح ستارة السقف؟"),
        "sunshade_close" to ("Should I close the sunshade?" to "أقفل ستارة السقف؟"),
        "trunk_open" to ("Should I open the trunk?" to "أفتح الشنطة؟"),
        "trunk_close" to ("Should I close the trunk?" to "أقفل الشنطة؟"),
        "doors_lock" to ("Should I lock the doors?" to "أقفل البيبان؟"),
        "doors_unlock" to ("Should I unlock the doors?" to "أفتح قفل البيبان؟"),
        "mode_eco" to ("Should I switch to eco mode?" to "أشغل وضع التوفير؟"),
        "mode_sport" to ("Should I switch to sport mode?" to "أشغل الوضع الرياضي؟"),
        "mode_normal" to ("Should I switch to normal mode?" to "أرجع للوضع العادي؟"),
    )

    val labels: Set<String> get() = QUESTIONS.keys
}

/** The model's actions as ordinary commands of the car. Pure. */
internal object MeaningCommands {

    /** The commands of [label] for whoever sits in [seat], or null when this car state or seat has none. */
    fun of(label: String, seat: SpeakerSeat, car: DiParsData?): List<String>? {
        val (id, value) = climate(label, seat, car) ?: idAt(label, seat)?.let { it to null } ?: return null
        return AgentCommandCatalog.resolve(id, value)?.let(::listOf)
    }

    /** Commands that start from what the climate control does now. */
    private fun climate(label: String, seat: SpeakerSeat, car: DiParsData?): Pair<String, Int?>? {
        val temp = car?.acTemp?.takeIf { car.acStatus == 1 }
        val fan = car?.fanLevel?.takeIf { car.acStatus == 1 && it in 1..MAX_FAN }
        return when (label) {
            "cooler" -> temp?.let { degrees(it - STEP) } ?: ("ac_on" to null)
            "warmer" -> temp?.let { degrees(it + STEP) } ?: idAt("seat_heat_on", seat)?.let { it to null }
            "fan_up" -> fan?.let { "ac_fan_level" to minOf(it + 1, MAX_FAN) }
            "fan_down" -> fan?.let { "ac_fan_level" to maxOf(it - 1, 1) }
            else -> null
        }
    }

    private fun degrees(target: Int): Pair<String, Int?> = "ac_set_temp" to target.coerceIn(MIN_TEMP, MAX_TEMP)

    private fun idAt(label: String, seat: SpeakerSeat): String? {
        val place = seat.name.lowercase(java.util.Locale.ROOT)
        return WINDOWS[label]?.let { "window_${place}_$it" }
            ?: SEATS[label]?.takeIf { seat.isFront }?.let { (what, level) -> "${what}_${place}_$level" }
            ?: SAME_FOR_ALL[label]
    }

    private val WINDOWS = mapOf("window_open" to "open", "window_half" to "half", "window_close" to "close")

    // The rear seats have no command of this kind.
    private val SEATS = mapOf(
        "seat_heat_on" to ("seat_heat" to "2"), "seat_heat_off" to ("seat_heat" to "off"),
        "seat_cool_on" to ("seat_vent" to "2"), "seat_cool_off" to ("seat_vent" to "off"),
    )

    private val SAME_FOR_ALL = mapOf(
        "all_windows_open" to "windows_open_all", "all_windows_close" to "windows_close_all",
        "ac_on" to "ac_on", "ac_off" to "ac_off", "defrost_on" to "defrost_front_on",
        "lights_inside_on" to "light_interior_on", "lights_inside_off" to "light_interior_off",
        "sunshade_open" to "sunshade_open", "sunshade_close" to "sunshade_close",
        "trunk_open" to "trunk_open", "trunk_close" to "trunk_close",
        "doors_lock" to "doors_lock", "doors_unlock" to "doors_unlock",
        "mode_eco" to "drive_mode_eco", "mode_sport" to "drive_mode_sport", "mode_normal" to "drive_mode_normal",
    )

    private const val STEP = 2
    private const val MIN_TEMP = 16
    private const val MAX_TEMP = 33
    private const val MAX_FAN = 7
}

/** The answer to "Should I …?", in either language whatever the setting: a short answer is easily heard
 *  by the wrong recognizer. Null when it is something else. Pure. */
internal object YesNo {
    private val YES = words(
        "yes|yeah|yep|yup|sure|ok|okay|please|yes please|do it|go ahead|of course|please do|yes do it|yes sure|aywa|aiwa|" +
            "ايوه|ايوا|ايوه طبعا|اه|اها|نعم|تمام|ماشي|اوكي|ياريت|يا ريت|طبعا|اكيد|يلا|من فضلك|لو سمحت|ايوه لو سمحت|ايوه من فضلك|ايوه اعمل كده",
    )
    private val NO = words("no|nope|nah|no thanks|no thank you|dont|do not|never mind|forget it|cancel|لا|لا شكرا|لاء|لا لا|بلاش|خلاص|مش عايز|لا خلاص")

    fun read(text: String): Boolean? = when (MeaningText.normalize(text)) {
        in YES -> true
        in NO -> false
        else -> null
    }

    private fun words(list: String): Set<String> = list.split('|').map(MeaningText::normalize).toSet()
}
