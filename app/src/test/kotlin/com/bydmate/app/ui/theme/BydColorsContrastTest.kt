package com.bydmate.app.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BydColorsContrastTest {

    private fun contrastRatio(fg: Color, bg: Color): Float {
        val l1 = fg.luminance()
        val l2 = bg.luminance()
        val maxL = maxOf(l1, l2)
        val minL = minOf(l1, l2)
        return (maxL + 0.05f) / (minL + 0.05f)
    }

    private fun assertWcagAa(label: String, fg: Color, bg: Color) {
        val ratio = contrastRatio(fg, bg)
        assertTrue(
            "$label contrast ratio $ratio is below WCAG AA 4.5:1",
            ratio >= 4.5f
        )
    }

    @Test
    fun `dark and light palettes keep the car's own colours`() {
        assertFalse(DarkBydColors.isLight)
        assertTrue(LightBydColors.isLight)

        assertEquals(Color(0xFF0A1016), DarkBydColors.navyDark)
        assertEquals(Color(0xFFF1F3F5), LightBydColors.navyDark)
        assertEquals(Color(0xFFFFFFFF), LightBydColors.cardSurface)
        assertEquals(Color(0xFF74ADEE), DarkBydColors.accent)
        assertEquals(Color(0xFF1F5FA8), LightBydColors.accent)
    }

    @Test
    fun `dark palette satisfies WCAG AA 4_5 contrast invariants`() {
        assertPaletteContrast("Dark", DarkBydColors)
    }

    @Test
    fun `light palette satisfies WCAG AA 4_5 contrast invariants`() {
        assertPaletteContrast("Light", LightBydColors)
    }

    private fun assertPaletteContrast(paletteName: String, colors: BydColors) {
        assertWcagAa("$paletteName onAccent on accent", colors.onAccent, colors.accent)
        assertWcagAa("$paletteName onAction on actionFill", colors.onAction, colors.actionFill)
        assertWcagAa("$paletteName onSelected on selectedFill", colors.onSelected, colors.selectedFill)
        assertWcagAa("$paletteName accent on background", colors.accent, colors.navyDark)
        assertWcagAa("$paletteName textSecondary on background", colors.textSecondary, colors.navyDark)
        assertWcagAa("$paletteName onDanger on socRed", colors.onDanger, colors.socRed)
        assertWcagAa("$paletteName textPrimary on cardSurface", colors.textPrimary, colors.cardSurface)
        assertWcagAa("$paletteName textPrimary on cardSurfaceElevated", colors.textPrimary, colors.cardSurfaceElevated)
        assertWcagAa("$paletteName textPrimary on navyDark", colors.textPrimary, colors.navyDark)
        assertWcagAa("$paletteName textSecondary on cardSurface", colors.textSecondary, colors.cardSurface)
        assertWcagAa("$paletteName textSecondary on cardSurfaceElevated", colors.textSecondary, colors.cardSurfaceElevated)
        assertWcagAa("$paletteName accent on cardSurface", colors.accent, colors.cardSurface)
    }
}
