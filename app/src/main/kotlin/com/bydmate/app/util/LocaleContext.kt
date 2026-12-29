package com.bydmate.app.util

import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import com.bydmate.app.data.local.LocalePreferences
import java.util.Locale

/**
 * Returns a [Context] configured with the app's user-selected language
 * ([LocalePreferences]), falling back to Russian — matching
 * `MainActivity.attachBaseContext` / `MainActivity.DEFAULT_LANG`.
 *
 * Use for any locale-sensitive formatting or `getString` performed OFF the
 * Activity context (e.g. from a ViewModel holding `@ApplicationContext`, which
 * is NOT localized and stays on the head unit's system locale — often zh/en).
 *
 * Build on demand; do NOT cache the result — the application context keeps the
 * old locale after a language switch, so a cached localized context would go stale.
 */
fun Context.appLocalizedContext(): Context = localizedContext(appLanguageTag())

/** The app's chosen language tag; Russian when nothing is stored yet. */
internal fun Context.appLanguageTag(): String = LocalePreferences(this).getLanguage() ?: "ru"

/**
 * The locale to run the UI in for the stored language code. Arabic keeps Latin digits: code across
 * the app formats numbers and reads them back, and the car's own screens show Latin digits too.
 */
fun appLocaleFor(lang: String): Locale = Locale.forLanguageTag(appLocaleTag(lang))

internal fun appLocaleTag(lang: String): String = if (lang == "ar") "ar-u-nu-latn" else lang

internal fun Context.localizedContext(lang: String): Context {
    val config = Configuration(resources.configuration).apply {
        setLocale(appLocaleFor(lang))
    }
    return createConfigurationContext(config)
}

/** Points these resources at the app language [lang] in place. */
fun Resources.switchLocale(lang: String) {
    val cfg = Configuration(configuration).apply { setLocale(appLocaleFor(lang)) }
    @Suppress("DEPRECATION")
    updateConfiguration(cfg, displayMetrics)
}
