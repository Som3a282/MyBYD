package com.bydmate.app.ui.components

import androidx.compose.material3.SwitchColors
import androidx.compose.material3.SwitchDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import com.bydmate.app.R
import com.bydmate.app.domain.BatteryThresholds
import com.bydmate.app.ui.theme.BydColors
import com.bydmate.app.ui.theme.BydTheme
import com.bydmate.app.ui.theme.DarkBydColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

// -- Helper functions --

fun socColor(soc: Int, colors: BydColors = DarkBydColors): Color = when {
    soc < BatteryThresholds.SOC_CRIT -> colors.socRed
    soc < BatteryThresholds.SOC_WARN -> colors.socYellow
    else -> colors.socGreen
}

data class ConsumptionThresholds(val good: Double, val bad: Double) {
    companion object {
        val Default = ConsumptionThresholds(good = 20.0, bad = 30.0)
    }
}

// Provided by MainActivity / WidgetController from SettingsRepository so user-edited
// thresholds in Settings actually recolor every screen and the floating widget.
val LocalConsumptionThresholds = compositionLocalOf { ConsumptionThresholds.Default }

// Pure helper — testable without Compose runtime.
fun consumptionColor(
    kwhPer100km: Double,
    good: Double,
    bad: Double,
    colors: BydColors = DarkBydColors,
): Color = when {
    kwhPer100km < good -> colors.consumptionGood
    kwhPer100km <= bad -> colors.consumptionMid
    else -> colors.consumptionBad
}

// Composable overload — reads thresholds and theme colors from CompositionLocals so existing
// `consumptionColor(value)` callsites pick up user-configured thresholds and active theme.
@Composable
@ReadOnlyComposable
fun consumptionColor(kwhPer100km: Double): Color {
    val t = LocalConsumptionThresholds.current
    return consumptionColor(kwhPer100km, t.good, t.bad, BydTheme.colors)
}

fun formatTime(ts: Long): String {
    val sdf = SimpleDateFormat("HH:mm", Locale.getDefault())
    return sdf.format(Date(ts))
}

/** [datePattern] is the per-locale short date (see `trip_row_date_pattern`), e.g. `dd.MM`. */
fun formatDateTime(ts: Long, datePattern: String = "dd.MM"): String {
    val sdf = SimpleDateFormat("$datePattern  HH:mm", Locale.getDefault())
    return sdf.format(Date(ts))
}

fun formatDuration(context: android.content.Context, startTs: Long, endTs: Long): String {
    val durationMs = endTs - startTs
    val hours = TimeUnit.MILLISECONDS.toHours(durationMs)
    val minutes = TimeUnit.MILLISECONDS.toMinutes(durationMs) % 60
    return if (hours > 0) context.getString(R.string.common_duration_hours_minutes, hours.toInt(), minutes.toInt())
    else context.getString(R.string.common_duration_minutes, minutes.toInt())
}

// Language-neutral h:mm form (1:32, 0:05) for cells too narrow for formatDuration's words.
fun formatDurationCompact(startTs: Long, endTs: Long): String {
    val totalMin = ((endTs - startTs) / 60_000L).coerceAtLeast(0L)
    return "%d:%02d".format(totalMin / 60, totalMin % 60)
}

// Unified Switch style across the app, contrast-safe in both Dark and Light themes.
@Composable
fun bydSwitchColors(): SwitchColors {
    val colors = BydTheme.colors
    return SwitchDefaults.colors(
        checkedThumbColor = colors.switchThumb,
        checkedTrackColor = colors.switchOn,
        checkedBorderColor = Color.Transparent,
        uncheckedThumbColor = colors.cardSurface,
        uncheckedTrackColor = colors.cardBorder,
        uncheckedBorderColor = colors.textMuted,
    )
}
