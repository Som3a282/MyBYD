package com.bydmate.app.data.local

import org.junit.Assert.assertEquals
import org.junit.Test

class LocaleBootstrapTest {

    @Test
    fun `offered languages are kept`() {
        assertEquals("en", decideLanguage("en"))
        assertEquals("ar", decideLanguage("ar"))
    }

    @Test
    fun `nothing stored or a language no longer offered becomes English`() {
        assertEquals("en", decideLanguage(null))
        assertEquals("en", decideLanguage("ru"))
    }
}
