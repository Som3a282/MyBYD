package com.bydmate.app.voice

import android.content.SharedPreferences

private const val KEY_TTS_VOICE = "tts_voice"

/**
 * Gives the assistant a language and a voice that speaks it before anything reads them: the app
 * language on a fresh install, or in place of a stored one the app no longer offers. A language
 * already stored from the offered ones is left alone.
 */
internal fun seedVoiceLanguage(voicePrefs: SharedPreferences, appLang: String) {
    val stored = voicePrefs.getString(VoiceLanguage.PREF_KEY, null)
    if (VoiceLanguage.SELECTABLE.none { it.code == stored }) followVoiceLanguage(voicePrefs, appLang)
}

/** Makes the assistant speak [appLang]: the first-run wizard, where the app language is chosen after the seed. */
internal fun followVoiceLanguage(voicePrefs: SharedPreferences, appLang: String) {
    val language = VoiceLanguage.SELECTABLE.firstOrNull { it.code == appLang } ?: VoiceLanguage.EN
    val gender = if (voicePrefs.getString("agent_gender", "m") == "f") TtsGender.FEMALE else TtsGender.MALE
    val editor = voicePrefs.edit().putString(VoiceLanguage.PREF_KEY, language.code)
    val voice = voicePrefs.getString(KEY_TTS_VOICE, null)?.let(TtsVoiceCatalog::byId)
    if (voice?.speaks(language) != true) {
        TtsVoiceCatalog.byGender(gender, language).firstOrNull()?.let { editor.putString(KEY_TTS_VOICE, it.id) }
    }
    editor.apply()
}
