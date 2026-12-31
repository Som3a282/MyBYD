@file:Suppress("MatchingDeclarationName")

package com.bydmate.app.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/**
 * Semantic color tokens for the dark and light themes, taken from the look of the car's own screens:
 * flat neutral surfaces, blue for actions, a grey fill for what is selected, green only for "on" and "healthy".
 * Flat value-only @Immutable class (no collections) for Compose Strong Skipping Mode.
 */
@Immutable
@Suppress("LongParameterList")
data class BydColors(
    val isLight: Boolean,
    val navyDark: Color,
    val navyDeep: Color,
    val navyMid: Color,
    val cardSurface: Color,
    val cardSurfaceElevated: Color,
    val cardBorder: Color,
    val divider: Color,
    val barTrack: Color,
    val accent: Color,
    val accentBg: Color,
    val accentBorder: Color,
    val onAccent: Color,
    val actionFill: Color,
    val onAction: Color,
    val selectedFill: Color,
    val onSelected: Color,
    val switchOn: Color,
    val switchThumb: Color,
    val accentBlue: Color,
    val accentBlueBg: Color,
    val accentOrange: Color,
    val accentTeal: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val socGreen: Color,
    val socGreenBg: Color,
    val socGreenBorder: Color,
    val socYellow: Color,
    val socYellowBg: Color,
    val socYellowBorder: Color,
    val socRed: Color,
    val socRedBg: Color,
    val socRedBorder: Color,
    val onDanger: Color,
    val consumptionGood: Color,
    val consumptionMid: Color,
    val consumptionBad: Color,
    val chartGrid: Color,
    val navBarBackground: Color,
    val navIndicator: Color,
    val navInactive: Color,
    val scrim: Color,
)

val DarkBydColors = BydColors(
    isLight = false,
    navyDark = Color(0xFF0A1016),
    navyDeep = Color(0xFF0A1016),
    navyMid = Color(0xFF121A21),
    cardSurface = Color(0xFF121A21),
    cardSurfaceElevated = Color(0xFF1C262E),
    cardBorder = Color(0xFF2A313A),
    divider = Color(0xFF1D232A),
    barTrack = Color(0xFF232A32),
    accent = Color(0xFF74ADEE),
    accentBg = Color(0x2474ADEE),
    accentBorder = Color(0x6674ADEE),
    onAccent = Color(0xFF0A1016),
    actionFill = Color(0xFF2467B5),
    onAction = Color(0xFFFFFFFF),
    selectedFill = Color(0xFFD8DDE6),
    onSelected = Color(0xFF10151C),
    switchOn = Color(0xFF45A45F),
    switchThumb = Color(0xFFFFFFFF),
    accentBlue = Color(0xFF74ADEE),
    accentBlueBg = Color(0x2474ADEE),
    accentOrange = Color(0xFFE39A5B),
    accentTeal = Color(0xFF6FB7B7),
    textPrimary = Color(0xFFE4E7EA),
    textSecondary = Color(0xFFA3ABB4),
    textMuted = Color(0xFF848D97),
    socGreen = Color(0xFF5DBB76),
    socGreenBg = Color(0x1F5DBB76),
    socGreenBorder = Color(0x595DBB76),
    socYellow = Color(0xFFE3B341),
    socYellowBg = Color(0x24E3B341),
    socYellowBorder = Color(0x6BE3B341),
    socRed = Color(0xFFEB6A60),
    socRedBg = Color(0x26EB6A60),
    socRedBorder = Color(0x73EB6A60),
    onDanger = Color(0xFF0A1016),
    consumptionGood = Color(0xFF5DBB76),
    consumptionMid = Color(0xFFE3B341),
    consumptionBad = Color(0xFFEB6A60),
    chartGrid = Color(0xFF20272E),
    navBarBackground = Color(0xFF0A1016),
    navIndicator = Color(0xFF333F49),
    navInactive = Color(0xFFC3C9D0),
    scrim = Color(0xCC000000),
)

val LightBydColors = BydColors(
    isLight = true,
    navyDark = Color(0xFFF1F3F5),
    navyDeep = Color(0xFFF1F3F5),
    navyMid = Color(0xFFE8EBEE),
    cardSurface = Color(0xFFFFFFFF),
    cardSurfaceElevated = Color(0xFFE9ECEF),
    cardBorder = Color(0xFFCFD5DB),
    divider = Color(0xFFDDE1E6),
    barTrack = Color(0xFFDADFE4),
    accent = Color(0xFF1F5FA8),
    accentBg = Color(0x1A1F5FA8),
    accentBorder = Color(0x591F5FA8),
    onAccent = Color(0xFFFFFFFF),
    actionFill = Color(0xFF2467B5),
    onAction = Color(0xFFFFFFFF),
    selectedFill = Color(0xFFCBD3DB),
    onSelected = Color(0xFF12171C),
    switchOn = Color(0xFF35894D),
    switchThumb = Color(0xFFFFFFFF),
    accentBlue = Color(0xFF1F5FA8),
    accentBlueBg = Color(0x1A1F5FA8),
    accentOrange = Color(0xFF9C5412),
    accentTeal = Color(0xFF1F6F70),
    textPrimary = Color(0xFF14191E),
    textSecondary = Color(0xFF4A545E),
    textMuted = Color(0xFF5E6872),
    socGreen = Color(0xFF27713D),
    socGreenBg = Color(0x1C27713D),
    socGreenBorder = Color(0x5927713D),
    socYellow = Color(0xFF8A5A00),
    socYellowBg = Color(0x1C8A5A00),
    socYellowBorder = Color(0x618A5A00),
    socRed = Color(0xFFB3322A),
    socRedBg = Color(0x1CB3322A),
    socRedBorder = Color(0x61B3322A),
    onDanger = Color(0xFFFFFFFF),
    consumptionGood = Color(0xFF27713D),
    consumptionMid = Color(0xFF8A5A00),
    consumptionBad = Color(0xFFB3322A),
    chartGrid = Color(0xFFDADFE4),
    navBarBackground = Color(0xFFF1F3F5),
    navIndicator = Color(0xFFCBD3DB),
    navInactive = Color(0xFF333C45),
    scrim = Color(0x80101418),
)

/** Tokens of the floating widget's "Calm" theme: a translucent card, so most of them carry alpha. */
@Immutable
data class WidgetCalmColors(
    val fillStart: Color,
    val fillEnd: Color,
    val highlight: Color,
    val text: Color,
    val icon: Color,
    val divider: Color,
)

val DarkWidgetCalmColors = WidgetCalmColors(
    fillStart = Color(0xBD0C182E),
    fillEnd = Color(0x80142A4C),
    highlight = Color(0xBFFFFFFF),
    text = Color(0xEBFFFFFF),
    icon = Color(0xB3FFFFFF),
    divider = Color(0x14FFFFFF),
)

val LightWidgetCalmColors = WidgetCalmColors(
    fillStart = Color(0xCCECF1F8),
    fillEnd = Color(0xA8FFFFFF),
    highlight = Color(0xFFFFFFFF),
    text = Color(0xFF0F172A),
    icon = Color(0xA60F172A),
    divider = Color(0x140F172A),
)

fun widgetCalmColors(isLight: Boolean): WidgetCalmColors =
    if (isLight) LightWidgetCalmColors else DarkWidgetCalmColors

/** Theme-aware color tokens for the holiday persona unlock celebration modal and confetti. */
data class HolidayUnlockColors(
    val scrim: Color,
    val topGlow: Color,
    val gold: Color,
    val goldBg: Color,
    val goldBorder: Color,
    val santaAccent: Color,
    val onSantaAccent: Color,
    val santaBg: Color,
    val santaBorder: Color,
    val reindeerAccent: Color,
    val reindeerBg: Color,
    val reindeerBorder: Color,
    val quoteBg: Color,
    val snow: Color,
    val confetti: List<Color>,
)

val DarkHolidayUnlockColors = HolidayUnlockColors(
    scrim = Color(0xBD03070E),
    topGlow = Color(0x40F7BA1E),
    gold = Color(0xFFF7BA1E),
    goldBg = Color(0x24F7BA1E),
    goldBorder = Color(0x6BF7BA1E),
    santaAccent = Color(0xFFD63B2A),
    onSantaAccent = Color(0xFFFFFFFF),
    santaBg = Color(0x1FFF6B57),
    santaBorder = Color(0x61FF6B57),
    reindeerAccent = Color(0xFF3DDC84),
    reindeerBg = Color(0x1F3DDC84),
    reindeerBorder = Color(0x613DDC84),
    quoteBg = Color(0x36000000),
    snow = Color(0xFFFFFFFF),
    confetti = listOf(
        Color(0xFFF7BA1E),
        Color(0xFF3DDC84),
        Color(0xFFFF6B57),
        Color(0xFF5BE4FF),
        Color(0xFFFFFFFF),
        Color(0xFFFFE07A),
    ),
)

val LightHolidayUnlockColors = HolidayUnlockColors(
    scrim = Color(0x7A101926),
    topGlow = Color(0x33F7BA1E),
    gold = Color(0xFF9A6200),
    goldBg = Color(0x29F7BA1E),
    goldBorder = Color(0x66B87900),
    santaAccent = Color(0xFFC93B2B),
    onSantaAccent = Color(0xFFFFFFFF),
    santaBg = Color(0x14C93B2B),
    santaBorder = Color(0x4DC93B2B),
    reindeerAccent = Color(0xFF138A4B),
    reindeerBg = Color(0x14138A4B),
    reindeerBorder = Color(0x4D138A4B),
    quoteBg = Color(0xCCFFFFFF),
    snow = Color(0xFFFFFFFF),
    confetti = listOf(
        Color(0xFFE09F00),
        Color(0xFF138A4B),
        Color(0xFFD94332),
        Color(0xFF0284C7),
        Color(0xFFFFFFFF),
        Color(0xFFF59E0B),
    ),
)

fun holidayUnlockColors(isLight: Boolean): HolidayUnlockColors =
    if (isLight) LightHolidayUnlockColors else DarkHolidayUnlockColors

/**
 * Calm glass, recessed well, capsule pill and subtle 2.5D polish tokens (Design System v5.2).
 * Flat value-only @Immutable holder so Compose Strong Skipping stays active without bloating [BydColors].
 */
@Immutable
@Suppress("LongParameterList")
data class BydPolishColors(
    val glassTop: Color,
    val glassBottom: Color,
    val glassBorder: Color,
    val glassHighlight: Color,
    val rowGlassTop: Color,
    val rowGlassBottom: Color,
    val rowGlassBorder: Color,
    val rowGlassHighlight: Color,
    val wellBackground: Color,
    val wellTrack: Color,
    val wellInnerShadow: Color,
    val wellInnerHighlight: Color,
    val pillTray: Color,
    val pillActiveTop: Color,
    val pillActiveBottom: Color,
    val pillActiveBorder: Color,
    val gaugeLensCenter: Color,
    val gaugeLensMid: Color,
    val gaugeLensEdge: Color,
    val gaugeTrack: Color,
    val gaugeArcHighlight: Color,
    val carSpecular: Color,
    val carGroundShadow: Color,
)

val DarkBydPolishColors = BydPolishColors(
    glassTop = Color(0xFF121A21),
    glassBottom = Color(0xFF121A21),
    glassBorder = Color(0xFF1D232A),
    glassHighlight = Color(0x00FFFFFF),
    rowGlassTop = Color(0xFF0A1016),
    rowGlassBottom = Color(0xFF0A1016),
    rowGlassBorder = Color(0xFF1D232A),
    rowGlassHighlight = Color(0x00FFFFFF),
    wellBackground = Color(0xFF121A21),
    wellTrack = Color(0xFF232A32),
    wellInnerShadow = Color(0x00000000),
    wellInnerHighlight = Color(0x00FFFFFF),
    pillTray = Color(0xFF171C22),
    pillActiveTop = Color(0xFF333F49),
    pillActiveBottom = Color(0xFF333F49),
    pillActiveBorder = Color(0x00FFFFFF),
    gaugeLensCenter = Color(0xB80A1628),
    gaugeLensMid = Color(0x850D1B2A),
    gaugeLensEdge = Color(0x140D1B2A),
    gaugeTrack = Color(0xFF232A32),
    gaugeArcHighlight = Color(0xFF5DBB76),
    carSpecular = Color(0x33FFFFFF),
    carGroundShadow = Color(0x52000000),
)

val LightBydPolishColors = BydPolishColors(
    glassTop = Color(0xFFFFFFFF),
    glassBottom = Color(0xFFFFFFFF),
    glassBorder = Color(0xFFDDE1E6),
    glassHighlight = Color(0x00FFFFFF),
    rowGlassTop = Color(0xFFF1F3F5),
    rowGlassBottom = Color(0xFFF1F3F5),
    rowGlassBorder = Color(0xFFDDE1E6),
    rowGlassHighlight = Color(0x00FFFFFF),
    wellBackground = Color(0xFFFFFFFF),
    wellTrack = Color(0xFFDADFE4),
    wellInnerShadow = Color(0x00000000),
    wellInnerHighlight = Color(0x00FFFFFF),
    pillTray = Color(0xFFE2E6EA),
    pillActiveTop = Color(0xFFFFFFFF),
    pillActiveBottom = Color(0xFFFFFFFF),
    pillActiveBorder = Color(0x00FFFFFF),
    gaugeLensCenter = Color(0xD6F8FAFC),
    gaugeLensMid = Color(0x9EF1F5F9),
    gaugeLensEdge = Color(0x0DF1F5F9),
    gaugeTrack = Color(0xFFDADFE4),
    gaugeArcHighlight = Color(0xFF27713D),
    carSpecular = Color(0xD1FFFFFF),
    carGroundShadow = Color(0x260F172A),
)

fun bydPolishColors(isLight: Boolean): BydPolishColors =
    if (isLight) LightBydPolishColors else DarkBydPolishColors
