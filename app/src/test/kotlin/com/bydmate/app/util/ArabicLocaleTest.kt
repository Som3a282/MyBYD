package com.bydmate.app.util

import android.content.Context
import android.view.View
import com.bydmate.app.R
import com.bydmate.app.voice.TtsVoiceCatalog
import com.bydmate.app.voice.VoiceLanguage
import com.bydmate.app.voice.followVoiceLanguage
import com.bydmate.app.voice.seedVoiceLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], application = android.app.Application::class)
class ArabicLocaleTest {

    private val context: Context = RuntimeEnvironment.getApplication()

    @Test fun arabic_context_is_rtl_and_keeps_latin_digits() {
        val ar = context.localizedContext("ar")
        assertEquals(View.LAYOUT_DIRECTION_RTL, ar.resources.configuration.layoutDirection)
        assertEquals("إلغاء", ar.getString(R.string.projection_extended_confirm_cancel))
        assertTrue(ar.getString(R.string.settings_tariff_recalc_done, 42, 7).contains("42"))
        assertEquals("12.5", String.format(appLocaleFor("ar"), "%.1f", 12.5))
        assertEquals("ar", appLocaleFor("ar").language)
        assertEquals(Locale.ENGLISH, appLocaleFor("en"))
    }

    /** The base strings are Russian: a key missing from values-ar would show Russian to the driver. */
    @Test fun arabic_strings_have_every_english_key() {
        val key = Regex("<(?:string|plurals) name=\"([^\"]+)\"")
        fun keys(dir: String) = File("src/main/res/$dir").listFiles()!!
            .flatMap { f -> key.findAll(f.readText()).map { it.groupValues[1] } }.toSet()
        assertEquals(emptySet<String>(), keys("values-en") - keys("values-ar"))
    }

    @Test fun a_fresh_install_gets_a_voice_that_speaks_the_app_language() {
        val prefs = context.getSharedPreferences("seed_test", Context.MODE_PRIVATE)
        for (code in listOf("ar", "en")) {
            prefs.edit().clear().commit()
            seedVoiceLanguage(prefs, code)
            val language = VoiceLanguage.fromCode(prefs.getString(VoiceLanguage.PREF_KEY, null))
            assertEquals(code, language.code)
            assertTrue(TtsVoiceCatalog.byId(prefs.getString("tts_voice", null)!!).speaks(language))
        }
        seedVoiceLanguage(prefs, "ar")
        assertEquals("a stored language is kept", "en", prefs.getString(VoiceLanguage.PREF_KEY, null))
        followVoiceLanguage(prefs, "ar")
        assertEquals("the wizard's choice wins", "ar", prefs.getString(VoiceLanguage.PREF_KEY, null))
    }
}
