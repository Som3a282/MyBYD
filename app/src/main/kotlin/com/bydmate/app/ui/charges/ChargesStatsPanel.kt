package com.bydmate.app.ui.charges

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bydmate.app.R
import com.bydmate.app.domain.battery.BatteryState
import com.bydmate.app.domain.BatteryThresholds
import com.bydmate.app.domain.stats.ChargePlace
import com.bydmate.app.domain.stats.changePercent
import com.bydmate.app.ui.components.PanelHeading
import com.bydmate.app.ui.components.ShareLine
import com.bydmate.app.ui.components.StatHeadline
import com.bydmate.app.ui.components.StatLine
import com.bydmate.app.ui.components.changeNote
import com.bydmate.app.ui.tech.voltage12vColor
import com.bydmate.app.ui.theme.BydTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

private const val MIN_TREND_POINTS = 3

/** What the period took from the plug and what it cost, then the battery's life so far. */
@Composable
internal fun ChargesStatsPanel(state: ChargesUiState, modifier: Modifier = Modifier) {
    Column(modifier.verticalScroll(rememberScrollState()).padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        PeriodCharging(state)
        HorizontalDivider(color = BydTheme.colors.divider)
        LifetimeCharging(state)
        LowVoltageTrend(state)
        HorizontalDivider(color = BydTheme.colors.divider)
        BatteryTrends(state)
    }
}

@Composable
private fun PeriodCharging(state: ChargesUiState) {
    val summary = state.periodSummary
    StatHeadline(
        value = "%.1f".format(summary.totalKwh),
        unit = stringResource(R.string.charges_col_kwh),
        note = changeNote(changePercent(summary.totalKwh, state.previousKwh), state.period.stats),
    )
    Column {
        StatLine(stringResource(R.string.charges_stats_sessions), summary.sessionCount.toString())
        StatLine(stringResource(R.string.charges_stats_cost), "%.2f %s".format(summary.totalCost, state.currencySymbol))
        state.pricePerKwh?.let {
            StatLine(stringResource(R.string.stats_price_per_kwh), "%.2f %s".format(it, state.currencySymbol))
        }
    }
    state.shares.forEach { share ->
        ShareLine(stringResource(placeName(share.place)), stringResource(R.string.trips_kwh_decimal_value, share.kwh), share.part)
    }
}

private fun placeName(place: ChargePlace): Int = when (place) {
    ChargePlace.HOME_AC -> R.string.stats_home
    ChargePlace.PUBLIC_AC -> R.string.stats_public_ac
    ChargePlace.FAST_DC -> R.string.stats_fast_dc
}

@Composable
private fun LifetimeCharging(state: ChargesUiState) {
    PanelHeading(stringResource(R.string.charges_stats_lifetime_label))
    // After sleep the live counter is gone: the remembered one keeps the block and its cycles.
    val kwh = state.bmsLifetimeKwh?.takeIf { it >= BatteryState.MIN_COUNTER_KWH } ?: state.bmsLifetimeKwhLastKnown
    if (kwh == null) {
        QuietNote(stringResource(R.string.charges_lifetime_waiting))
        return
    }
    val km = state.bmsLifetimeKm
    Column {
        StatLine(stringResource(R.string.charges_stats_pumped_total), stringResource(R.string.charges_kwh_value, kwh))
        StatLine(stringResource(R.string.charges_stats_equiv_cycles), "%.1f".format(state.equivCycles))
        StatLine(stringResource(R.string.charges_stats_bms_mileage), km?.let { stringResource(R.string.trips_km_decimal_value, it) } ?: "—")
        StatLine(
            stringResource(R.string.charges_stats_per100km),
            km?.takeIf { it > 0 }?.let { stringResource(R.string.trips_kwh_decimal_value, kwh / it * 100.0) } ?: "—",
        )
    }
    if (state.sohSeries.size >= 2) {
        MiniLineChart(
            series = state.sohSeries,
            title = "SoH (%)",
            lineColor = BydTheme.colors.accent,
            valueFormat = { "%.0f".format(it) },
            axisLabels = state.sohOdometerRange?.let { (from, to) ->
                stringResource(R.string.charges_chart_axis_km, from.roundToInt()) to
                    stringResource(R.string.charges_chart_axis_km, to.roundToInt())
            },
        )
    }
}

/** The day's lowest 12 V: the resting voltage, before the DC-DC lifts it to 13.9 V. */
@Composable
private fun LowVoltageTrend(state: ChargesUiState) {
    val series = state.v12DailySeries
    if (series.size < 2) return
    val locale = Locale.getDefault()
    val axisLabels = remember(state.v12DateRange, locale) {
        state.v12DateRange?.let { (from, to) ->
            val dayFormat = SimpleDateFormat("dd MMM", locale)
            dayFormat.format(Date(from)) to dayFormat.format(Date(to))
        }
    }
    MiniLineChart(
        series = series,
        title = stringResource(R.string.charges_chart_12v_title),
        lineColor = voltage12vColor(series.last().toDouble(), BydTheme.colors),
        valueFormat = { "%.1f".format(it) },
        axisLabels = axisLabels,
        warnGuide = BatteryThresholds.V12_WARN.toFloat(),
        critGuide = BatteryThresholds.V12_CRIT.toFloat(),
        yMinOverride = minOf(series.min(), V12_CHART_FLOOR),
        yMaxOverride = maxOf(series.max(), V12_CHART_CEIL),
    )
}

@Composable
private fun BatteryTrends(state: ChargesUiState) {
    PanelHeading(stringResource(R.string.charges_stats_dynamics_label))
    if (state.cellDeltaSeries.size >= MIN_TREND_POINTS) {
        MiniLineChart(
            series = state.cellDeltaSeries,
            title = stringResource(R.string.charges_chart_cell_delta_title),
            lineColor = BydTheme.colors.accent,
            valueFormat = { "%.3f".format(it) },
        )
    } else {
        QuietNote(stringResource(R.string.charges_chart_cell_delta_placeholder, state.cellDeltaSeries.size))
    }
    if (state.batTempSeries.size >= MIN_TREND_POINTS) {
        MiniLineChart(
            series = state.batTempSeries,
            title = stringResource(R.string.charges_chart_bat_temp_title),
            lineColor = BydTheme.colors.accentOrange,
            valueFormat = { "%.1f".format(it) },
        )
    } else {
        QuietNote(stringResource(R.string.charges_chart_bat_temp_placeholder, state.batTempSeries.size))
    }
}

@Composable
private fun QuietNote(text: String) {
    Text(text, color = BydTheme.colors.textSecondary, fontSize = 15.sp)
}
