package com.bydmate.app.voice

/**
 * "Open my window", then "close it": what "it" is. A command that worked is remembered by the seat it
 * was spoken from, and the pronoun is replaced with that thing's name before the phrase is read again,
 * so every speed and safety check of a normal command still applies. English and Arabic. Pure.
 */
internal object ThatOne {

    /** Something that opens and closes, with a name each offline table understands. */
    enum class Target(private val labels: String, val en: String, val ar: String) {
        DRIVER("window_driver", "the driver window", "شباك السواق"),
        PASSENGER("window_passenger", "the passenger window", "شباك الراكب"),
        REAR_LEFT("window_rear_left", "the rear left window", "شباك خلفي شمال"),
        REAR_RIGHT("window_rear_right", "the rear right window", "شباك خلفي يمين"),
        ALL_WINDOWS("windows_(open|close|half|vent)_all", "all windows", "كل الشبابيك"),
        SUNROOF("sunroof", "the sunroof", "فتحة السقف"),
        SUNSHADE("sunshade", "the sunshade", "ستارة السقف"),
        TRUNK("trunk", "the trunk", "الشنطة"),
        MIRRORS("mirrors", "the mirrors", "المرايات"),
        AC("ac|ac_set", "the ac", "التكييف");

        private val pattern = Regex("(?:$labels)(_[a-z]+)?(=\\d+)?")
        val isOneWindow: Boolean get() = this <= REAR_RIGHT

        companion object {
            /** The one thing [labels] act on, or null when there are several or none of these. */
            fun of(labels: List<String>): Target? =
                labels.map { label -> entries.firstOrNull { it.pattern.matches(label) } }.distinct().singleOrNull()
        }
    }

    private val EN_VERBS = setOf("open", "close", "shut")
    private val AC_VERBS = mapOf("open" to "turn on", "close" to "turn off", "shut" to "turn off", "start" to "turn on", "stop" to "turn off")
    private val EN_PRONOUNS = setOf("it", "that", "them")
    private val AR_SUFFIXES = listOf("ها", "هم", "ه", "وا", "و")
    private val AR_VERBS = setOf("افتح", "اقفل", "قفل", "اغلق", "سكر", "ارفع", "نزل", "انزل", "طلع", "وارب")

    // "Stop!" while the shade moves. The windows have no such command.
    private val STOPS = setOf(Target.SUNSHADE, Target.SUNROOF)
    private val STOP_WORDS = setOf("stop", "halt", "pause", "وقف", "اوقف", "ستوب", "استوب", "قف")

    /** [text] with its pronoun replaced by [target], or null when it has none. */
    fun rewrite(text: String, language: VoiceLanguage, target: Target): String? {
        val name = if (language == VoiceLanguage.AR) target.ar else target.en
        val said = replacePronoun(text, language, name) ?: bareVerb(text, language, target)?.let { "$it $name" } ?: return null
        // Nobody opens an air conditioner in the command table.
        return if (target != Target.AC || language != VoiceLanguage.EN) said else said.split(' ').joinToString(" ") { AC_VERBS[it] ?: it }
    }

    /** "Close.", «اقفلي.»: the pronoun was not said, or the recognizer lost it. Never enough for the trunk. */
    private fun bareVerb(text: String, language: VoiceLanguage, target: Target): String? {
        if (target == Target.TRUNK) return null
        val verb = VoiceLangPack.of(language)?.words(text)?.distinct()?.singleOrNull() ?: return null
        if (target in STOPS && verb in STOP_WORDS) return if (language == VoiceLanguage.AR) "وقف" else "stop"
        return verb.takeIf { it in if (language == VoiceLanguage.AR) AR_VERBS else EN_VERBS }
    }

    /** The same phrase about the speaker's own window, for when it is unclear who is asking. */
    fun aboutOwnWindow(text: String, language: VoiceLanguage): String? =
        replacePronoun(text, language, if (language == VoiceLanguage.AR) "شباكي" else "my window")

    private fun replacePronoun(text: String, language: VoiceLanguage, name: String): String? {
        val words = VoiceLangPack.of(language)?.tokens(text) ?: return null
        val at = when (language) {
            // Never the first word: "that is nice" is not a command about a thing.
            VoiceLanguage.EN -> words.indexOfFirst { it in EN_PRONOUNS }.takeIf { it > 0 }
            VoiceLanguage.AR -> words.indexOfFirst { arabicVerb(it) != null }.takeIf { it >= 0 }
            else -> null
        } ?: return null
        val verb = if (language == VoiceLanguage.AR) arabicVerb(words[at]) else null
        return (words.take(at) + listOfNotNull(verb, name) + words.drop(at + 1)).joinToString(" ")
    }

    /** «اقفليه» to a woman, and «يقفلوا», which is how the recognizer writes a spoken «اقفله». */
    private fun plainVerb(word: String): String {
        val verb = if (word.startsWith('ي')) "ا" + word.drop(1) else word
        return ArabicVoiceText.imperative(verb) ?: verb
    }

    /** «اقفله», «اقفلها»: the verb without the pronoun attached to it. */
    private fun arabicVerb(word: String): String? =
        AR_SUFFIXES.firstNotNullOfOrNull { suffix ->
            word.removeSuffix(suffix).takeIf { it != word }?.let(::plainVerb)?.takeIf { it in AR_VERBS }
        }
}

/** The last thing each seat opened or closed, for a few minutes. */
internal class RecentTargets {
    private class Entry(val target: ThatOne.Target, val atMs: Long)

    private val bySeat = HashMap<SpeakerSeat?, Entry>()

    sealed interface Found {
        data class One(val target: ThatOne.Target) : Found
        /** Several people opened different windows and it is unclear who speaks now. */
        data object Unclear : Found
        data object Nothing : Found
    }

    @Synchronized
    fun remember(seat: SpeakerSeat?, target: ThatOne.Target?, nowMs: Long) {
        if (target == null) bySeat.remove(seat) else bySeat[seat] = Entry(target, nowMs)
    }

    /** The speaker's own first; someone who opened nothing means the latest thing anyone did. */
    @Synchronized
    fun find(seat: SpeakerSeat?, nowMs: Long): Found {
        bySeat.values.removeAll { nowMs - it.atMs !in 0..KEEP_MS }
        val latest = bySeat.values.maxByOrNull { it.atMs } ?: return Found.Nothing
        if (seat != null) return Found.One((bySeat[seat] ?: latest).target)
        val targets = bySeat.values.map { it.target }.distinct()
        return if (targets.size > 1 && targets.all { it.isOneWindow }) Found.Unclear else Found.One(latest.target)
    }

    private companion object {
        const val KEEP_MS = 180_000L
    }
}
