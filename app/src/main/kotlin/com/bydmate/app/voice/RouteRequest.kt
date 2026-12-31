package com.bydmate.app.voice

/**
 * "Navigate to City Stars", «وديني المعادي»: where the driver wants to go. Only openings that cannot be
 * anything else; "go to" and "let's go to" are also how people talk to each other. The place keeps its
 * own spelling: the map searches for it. English and Arabic. Pure.
 */
internal object RouteRequest {
    const val HOME = "home"
    const val WORK = "work"
    private const val MAX_WORDS = 8

    private const val POLITE_EN = "(?:(?:please|hey|ok|okay|can you|could you|would you|i want you to|i want to|i need to|i need)\\s+)*"
    private val EN = Regex(
        "^$POLITE_EN(?:" +
            "navigat(?:e|ed|es|ing|ion|or)(?:\\s+(?:me|us))?(?:\\s+to)?|" +
            "(?:take|drive|bring|get)\\s+(?:me|us)\\s+(?:to|home$|back to)|" +
            "(?:(?:get|give me|show me|start)\\s+)?(?:the\\s+)?(?:directions?|route|way)\\s+to|" +
            "(?:start|set|open)\\s+(?:the\\s+)?(?:navigation|navigator)\\s+to" +
            ")\\s*",
        RegexOption.IGNORE_CASE,
    )
    private val EN_TAIL = Regex("(?:\\s+(?:please|now|on waze|in waze|with waze|using waze|on the map|for me))+$", RegexOption.IGNORE_CASE)
    private val EN_HOME_WORK = mapOf(
        "home" to HOME, "my home" to HOME, "my house" to HOME, "the house" to HOME, "house" to HOME,
        "work" to WORK, "my work" to WORK, "the office" to WORK, "office" to WORK, "my office" to WORK,
    )
    // "Take me to him": somebody's talk, or a place nobody named.
    private val EN_NOWHERE = setOf("there", "here", "it", "that", "this", "him", "her", "them", "me", "to", "the", "a", "place", "somewhere")

    private const val TO = "(?:(?:الى|إلى|الي|إلي|على|علي|عند)\\s+)?"
    private val AR = Regex(
        "^(?:(?:لو سمحت|من فضلك|ممكن|يا ريت|عايزك|عايزاك)\\s+)*(?:" +
            "(?:و?وديني|ودّيني|ودينى|ودينا|توديني|وصلني|وصلنى|وصلنا|توصلني|خدني|خدنى|خذني|خدينى|خديني|خدنا|تاخدني)|" +
            "(?:انا\\s+)?(?:عايز|عايزة|عايزه|عاوز|عاوزة|عاوزه|محتاج|محتاجة|اريد|أريد)\\s+(?:اروح|أروح|نروح|اوصل|أوصل|الذهاب)|" +
            "(?:(?:افتح|افتحي|شغل|شغلي|ابدأ|ابدا|وريني|هات|هاتي)\\s+)?(?:ال)?(?:طريق|اتجاهات|ملاحة|ملاحه)(?=\\s+(?:الى|إلى|الي|إلي|على|علي|عند|ل))" +
            ")\\s+$TO",
    )
    private val AR_TAIL = Regex("(?:\\s+(?:لو سمحت|من فضلك|دلوقتي|على ويز|على الخريطة|علي الخريطه))+$")
    private val AR_HOME_WORK = mapOf(
        "البيت" to HOME, "بيت" to HOME, "بيتي" to HOME, "بيتى" to HOME, "المنزل" to HOME, "الدار" to HOME,
        "الشغل" to WORK, "شغل" to WORK, "شغلي" to WORK, "شغلى" to WORK, "العمل" to WORK, "المكتب" to WORK, "مكتبي" to WORK,
    )
    private val AR_NOWHERE = setOf("هناك", "هنا", "ده", "دي", "معاك", "معاكي", "عنده", "عندها", "ليه", "ليها")
    private val STARTS_WITH_LAM = setOf("لندن", "لبنان", "ليبيا", "لوران", "لوكسور", "لاجون")
    private const val MIN_WITH_LAM = 5

    /** The place asked for: [HOME], [WORK] or a name to search. Null when it is no request for a route. */
    fun of(text: String, language: VoiceLanguage): String? {
        val said = text.trim().trimEnd('.', '!', '?', '؟', '،', ',').trim()
        return when (language) {
            VoiceLanguage.EN -> english(said)
            VoiceLanguage.AR -> arabic(said)
            else -> null
        }?.takeIf { it.split(' ').size <= MAX_WORDS }
    }

    private fun english(said: String): String? {
        val opening = EN.find(said) ?: return null
        val place = said.substring(opening.range.last + 1).replace(EN_TAIL, "").trim()
        if (place.isEmpty()) return HOME.takeIf { opening.value.trim().endsWith(" home", ignoreCase = true) }
        val plain = place.lowercase(java.util.Locale.ROOT)
        return EN_HOME_WORK[plain] ?: place.takeIf { plain.split(' ').any { it !in EN_NOWHERE } }
    }

    private fun arabic(said: String): String? {
        val opening = AR.find("$said ") ?: return null
        val rest = said.drop(opening.range.last + 1).replace(AR_TAIL, "").trim()
        val place = withoutLam(rest)
        if (place.isEmpty() || place in AR_NOWHERE) return null
        return AR_HOME_WORK[place] ?: place
    }

    /** «للمعادي» -> «المعادي», «لسيتي ستارز» -> «سيتي ستارز». */
    private fun withoutLam(place: String): String {
        val first = place.substringBefore(' ')
        return when {
            place.startsWith("ل ") -> place.drop(2).trim()
            place.startsWith("لل") -> "ال" + place.drop(2)
            place.startsWith("ل") && first.length >= MIN_WITH_LAM && first !in STARTS_WITH_LAM -> place.drop(1)
            else -> place
        }
    }
}
