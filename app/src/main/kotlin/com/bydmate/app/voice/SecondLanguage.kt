package com.bydmate.app.voice

/** The other language of the "English and Arabic together" option, or null for the rest. */
fun VoiceLanguage.pair(): VoiceLanguage? = when (this) {
    VoiceLanguage.EN -> VoiceLanguage.AR
    VoiceLanguage.AR -> VoiceLanguage.EN
    else -> null
}

/** Reads a phrase the main recognizer already heard once more, with the other language's model. */
internal interface SecondOpinion {
    fun decode(samples: FloatArray): String
    fun warmUp()
}

/** Pure rules on which of the two languages a text is in. */
internal object SecondLanguage {
    private val ARABIC = Regex("\\p{IsArabic}")
    private val CYRILLIC = Regex("\\p{IsCyrillic}")
    private val LATIN = Regex("[A-Za-z]")

    /** The English model also knows Russian and writes Arabic speech down in Cyrillic letters. */
    fun isForeign(text: String, language: VoiceLanguage): Boolean =
        text.isBlank() || language == VoiceLanguage.EN && CYRILLIC.containsMatchIn(text)

    /** The language to say [text] in: Arabic letters are always read as Arabic, whatever is configured. */
    fun spokenIn(text: String, configured: VoiceLanguage, voice: TtsVoice): VoiceLanguage = when {
        ARABIC.containsMatchIn(text) && voice.speaks(VoiceLanguage.AR) -> VoiceLanguage.AR
        configured == VoiceLanguage.AR && LATIN.containsMatchIn(text) && !ARABIC.containsMatchIn(text) &&
            voice.speaks(VoiceLanguage.EN) -> VoiceLanguage.EN
        else -> configured
    }
}
