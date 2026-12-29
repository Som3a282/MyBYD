package com.bydmate.app.data.local

import com.bydmate.app.util.APP_LANGUAGES

/** App language to run with: the [stored] one when the app offers it, else English. */
fun decideLanguage(stored: String?): String =
    stored?.takeIf { code -> APP_LANGUAGES.any { it.first == code } } ?: "en"
