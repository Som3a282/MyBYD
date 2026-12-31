package com.bydmate.app.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import com.bydmate.app.ui.components.CapsuleTouchTargetMin
import com.bydmate.app.ui.trips.isPer100MetricEnabled
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Verifies contrast and non-degeneracy invariants of the Design System v5.2 polish tokens
 * across both Dark and Light palettes so text on glass cards, trip rows, and active capsule pills
 * stays readable at a glance.
 */
class BydPolishColorsTest {

    private fun contrastRatio(fg: Color, bg: Color): Float {
        val l1 = fg.luminance()
        val l2 = bg.luminance()
        return (maxOf(l1, l2) + 0.05f) / (minOf(l1, l2) + 0.05f)
    }

    private fun assertReadable(label: String, fg: Color, bg: Color, backdrop: Color, minRatio: Float = 4.5f) {
        val flattened = bg.compositeOver(backdrop)
        val ratio = contrastRatio(fg, flattened)
        assertTrue("$label contrast $ratio < $minRatio", ratio >= minRatio)
    }

    @Test
    fun `bydPolishColors resolves distinct dark and light sets`() {
        assertEquals(DarkBydPolishColors, bydPolishColors(isLight = false))
        assertEquals(LightBydPolishColors, bydPolishColors(isLight = true))
        assertTrue(LightBydPolishColors.glassTop.luminance() > DarkBydPolishColors.glassTop.luminance())
        assertTrue(LightBydPolishColors.wellBackground.luminance() > DarkBydPolishColors.wellBackground.luminance())
    }

    @Test
    fun `dark polish surfaces keep text and active accents WCAG AA readable`() {
        assertPolishContrast("Dark", DarkBydColors, DarkBydPolishColors)
    }

    @Test
    fun `light polish surfaces keep text and active accents WCAG AA readable`() {
        assertPolishContrast("Light", LightBydColors, LightBydPolishColors)
    }

    private fun assertPolishContrast(name: String, colors: BydColors, polish: BydPolishColors) {
        assertReadable("$name textPrimary on glassTop", colors.textPrimary, polish.glassTop, colors.navyDark)
        assertReadable("$name textPrimary on glassBottom", colors.textPrimary, polish.glassBottom, colors.navyDeep)
        assertReadable("$name textSecondary on glassTop", colors.textSecondary, polish.glassTop, colors.navyDark)
        assertReadable("$name textPrimary on rowGlassTop", colors.textPrimary, polish.rowGlassTop, colors.navyDark)
        assertReadable("$name textPrimary on rowGlassBottom", colors.textPrimary, polish.rowGlassBottom, colors.navyDeep)
        assertReadable("$name accent on glassBottom", colors.accent, polish.glassBottom, colors.navyDeep)
        assertReadable("$name onSelected on selectedFill", colors.onSelected, colors.selectedFill, colors.navyDark)
        assertReadable("$name textPrimary on navIndicator", colors.textPrimary, colors.navIndicator, colors.navyDark)

        val cardBg = polish.glassBottom.compositeOver(colors.navyDeep)
        assertReadable("$name textPrimary on wellBackground", colors.textPrimary, polish.wellBackground, cardBg)
        assertReadable("$name textSecondary on wellBackground", colors.textSecondary, polish.wellBackground, cardBg)
        assertReadable("$name accent on wellBackground", colors.accent, polish.wellBackground, cardBg)
        assertReadable("$name socYellow on wellBackground", colors.socYellow, polish.wellBackground, cardBg)
        if (colors.isLight) {
            assertReadable("$name textMuted on wellBackground", colors.textMuted, polish.wellBackground, cardBg)
        }
        assertReadable("$name textPrimary on warning TyreTile", colors.textPrimary, colors.socYellowBg, cardBg)
    }

    @Test
    fun `chart bars stay readable on the screen, faded ones included`() {
        for (colors in listOf(DarkBydColors, LightBydColors)) {
            val full = contrastRatio(colors.accent, colors.navyDark)
            val faded = contrastRatio(colors.accent.copy(alpha = 0.4f).compositeOver(colors.navyDark), colors.navyDark)
            assertTrue("bar contrast $full", full >= 3f)
            assertTrue("faded bar contrast $faded", faded >= 1.6f)
        }
    }

    @Test
    fun `isPer100MetricEnabled disables per-100 consumption tab for stops-only filter`() {
        assertFalse(isPer100MetricEnabled(stopsOnly = true))
        assertTrue(isPer100MetricEnabled(stopsOnly = false))
    }

    @Test
    fun `capsule touch targets meet 48 dp`() {
        assertTrue(CapsuleTouchTargetMin >= 48.dp)
    }
}
