package com.bydmate.app.voice

/** Commands as sentences to show and to ask about. English and Arabic. Pure. */
internal object CommandSentence {
    private val ASK_FIRST = Regex("(?:front_)?trunk_.*|doors_.*|car_.*|drive_mode_.*|mode_.*|windows?_.*(?:open|half|vent).*|sunroof_.*")
    private val EN_ASKS = Regex("^Should I (.+)\\?$")
    private val AR_FIRST = mapOf(
        "أفتح" to "افتح", "أقفل" to "اقفل", "أشغل" to "شغل", "أبرد" to "برد", "أدفي" to "دفي", "أعلي" to "علي", "أوطي" to "وطي",
        "أشيل" to "شيل", "أنور" to "نور", "أطفي" to "اطفي", "أرجع" to "ارجع",
    )

    /** A sentence we only think we heard must be confirmed when a mistake could do harm. */
    fun mustAsk(labels: List<String>): Boolean = labels.any(ASK_FIRST::matches)

    /** The same for clear words found inside a longer sentence: there a window is no reason to ask. */
    fun mustAskInside(labels: List<String>): Boolean = labels.any { ASK_FIRST.matches(it) && !it.startsWith("window") }

    fun didYouSay(sentence: String, language: VoiceLanguage): String =
        if (language == VoiceLanguage.AR) "قصدك: $sentence؟" else "Did you say: ${sentence.replaceFirstChar(Char::lowercaseChar)}?"

    /** What the meaning model understood, as a sentence: "Should I open your window?" -> "Open your window". */
    fun of(label: String, language: VoiceLanguage): String? {
        val question = Meaning.question(label, language) ?: return null
        if (language != VoiceLanguage.AR) {
            return EN_ASKS.find(question)?.groupValues?.get(1)?.replaceFirstChar(Char::uppercaseChar)
        }
        val words = question.trimEnd('؟').split(' ')
        return (listOf(AR_FIRST[words.first()] ?: words.first()) + words.drop(1)).joinToString(" ")
    }

    /** What is shown once the map app is open: it lists the matches, the driver picks one. */
    fun routeShown(place: String, app: String, saved: Boolean, online: Boolean, language: VoiceLanguage): String {
        val arabic = language == VoiceLanguage.AR
        return when {
            !online -> if (arabic) "مفيش إنترنت، ممكن $app ميلاقيش $place" else "No internet: $app may not find $place"
            saved -> if (arabic) "الطريق إلى $place في $app" else "Route to $place in $app"
            else -> if (arabic) "$place: اختاره في $app وابدأ" else "$place: choose it in $app to start"
        }
    }

    fun routeSentence(place: String, language: VoiceLanguage): String =
        if (language == VoiceLanguage.AR) "الطريق إلى $place" else "Navigate to $place"
}
