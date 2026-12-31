package com.bydmate.app.ui.dashboard

import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bydmate.app.R
import com.bydmate.app.data.local.entity.TripEntity
import com.bydmate.app.data.nativestack.VehicleKind
import com.bydmate.app.data.trips.TripCounterUi
import com.bydmate.app.domain.calculator.FuelTankMath
import com.bydmate.app.ui.components.BydCapsuleTab
import com.bydmate.app.ui.components.BydCapsuleTray
import com.bydmate.app.ui.components.consumptionColor
import com.bydmate.app.ui.components.formatDateTime
import com.bydmate.app.ui.theme.BydTheme
import com.bydmate.app.ui.widget.formatDurationShort
import kotlinx.coroutines.delay

private const val CLOCK_REFRESH_MS = 15_000L
private const val LATEST_TRIPS = 4

/** Screens and dialogs a row of the side panel opens. */
internal enum class DashboardLink { TECH, TRIPS, CHARGES, TEMPERATURE, TARIFFS, FUEL, INSIGHT }

internal class DashboardLinks(
    val open: (DashboardLink) -> Unit,
    val trip: (TripEntity) -> Unit,
    val counter: (Int) -> Unit,
    val resetCounter: (Int) -> Unit,
    val period: (DashboardPeriod) -> Unit,
)

/** Everything measured, as plain rows: this drive, the battery, a period, the counters, last trips. */
@Composable
internal fun DashboardSidePanel(state: DashboardUiState, links: DashboardLinks, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        ThisDrive(state, links)
        SectionGap()
        PeriodStats(state, links)
        SectionGap()
        BatteryFacts(state, links)
        SectionGap()
        CounterRow(R.string.dashboard_trip1_label, state.trip1, { links.counter(1) }) { links.resetCounter(1) }
        CounterRow(R.string.dashboard_trip2_label, state.trip2, { links.counter(2) }) { links.resetCounter(2) }
        InsightRow(state, { links.open(DashboardLink.INSIGHT) })
        SectionGap()
        LatestTrips(state, links)
    }
}

@Composable
private fun ThisDrive(state: DashboardUiState, links: DashboardLinks) {
    val context = LocalContext.current
    var duration by remember(state.sessionStartedAt) { mutableStateOf(formatDurationShort(context, state.sessionStartedAt)) }
    LaunchedEffect(state.sessionStartedAt) {
        while (true) {
            duration = formatDurationShort(context, state.sessionStartedAt)
            delay(CLOCK_REFRESH_MS)
        }
    }
    PanelTitle(stringResource(R.string.dashboard_this_drive))
    Facts {
        Fact("%.1f".format(state.tripDistanceKm ?: 0.0), stringResource(R.string.dashboard_unit_km), Modifier.weight(1f))
        Fact(duration, stringResource(R.string.dashboard_trip_driving_time_label), Modifier.weight(1f))
        Fact(
            state.consumption?.let { "%.1f".format(it) } ?: "—",
            stringResource(R.string.dashboard_unit_per100),
            Modifier.weight(1f),
            state.consumption?.let { consumptionColor(it) },
            { links.open(DashboardLink.TEMPERATURE) },
        )
    }
    PanelRow(
        stringResource(R.string.dashboard_cabin_outside),
        formatCabinOutside(state.insideTemp, state.exteriorTemp),
        onClick = { links.open(DashboardLink.TECH) },
    )
}

@Composable
private fun PeriodStats(state: DashboardUiState, links: DashboardLinks) {
    BydCapsuleTray(Modifier.fillMaxWidth()) {
        PERIOD_LABELS.forEach { (period, label) ->
            BydCapsuleTab(stringResource(label), state.period == period, { links.period(period) }, Modifier.weight(1f))
        }
    }
    Spacer(Modifier.height(4.dp))
    PanelRow(
        stringResource(R.string.dashboard_stat_distance),
        stringResource(R.string.dashboard_stat_km_value, state.totalKm),
        stringResource(R.string.dashboard_trip_count, state.tripCount),
        onClick = { links.open(DashboardLink.TRIPS) },
    )
    PanelRow(
        stringResource(R.string.dashboard_stat_energy),
        stringResource(R.string.dashboard_stat_kwh_value, state.totalKwh),
        state.periodLiters?.let { stringResource(R.string.dashboard_energy_fuel_subtitle, it) },
        onClick = { links.open(DashboardLink.CHARGES) },
    )
    val liters = periodLitersPer100(state.periodLiters, state.periodLitersKm)
    PanelRow(
        stringResource(R.string.dashboard_stat_consumption),
        if (state.avgConsumption > 0) stringResource(R.string.dashboard_trip_avg_value, "%.1f".format(state.avgConsumption)) else "—",
        liters?.let { stringResource(R.string.dashboard_consumption_fuel_value, it) },
        onClick = { links.open(DashboardLink.TEMPERATURE) },
    )
    PanelRow(
        stringResource(R.string.dashboard_stat_cost),
        "%.2f %s".format(state.totalCost, state.currencySymbol),
        state.periodFuelCost?.let { stringResource(R.string.dashboard_cost_split_subtitle, state.periodElecCost ?: 0.0, it) },
        onClick = { links.open(DashboardLink.TARIFFS) },
    )
}

private val PERIOD_LABELS = listOf(
    DashboardPeriod.TODAY to R.string.dashboard_period_day,
    DashboardPeriod.WEEK to R.string.dashboard_period_week,
    DashboardPeriod.MONTH to R.string.dashboard_period_month,
    DashboardPeriod.YEAR to R.string.dashboard_period_year,
    DashboardPeriod.ALL to R.string.dashboard_period_all,
)

@Composable
private fun BatteryFacts(state: DashboardUiState, links: DashboardLinks) {
    PanelTitle(stringResource(R.string.dashboard_battery_title))
    Facts {
        Fact(state.currentSoh?.let { "%.0f%%".format(it) } ?: "—", stringResource(R.string.dashboard_battery_health), Modifier.weight(1f), onClick = { links.open(DashboardLink.TECH) })
        Fact(
            state.avgBatTemp?.let { "$it°" } ?: "—", stringResource(R.string.dashboard_battery_temp_label), Modifier.weight(1f),
            alertColor(state.batteryHealthStatus), { links.open(DashboardLink.TECH) },
        )
        Fact(
            state.voltage12v?.let { stringResource(R.string.dashboard_voltage_value, it) } ?: "—",
            stringResource(R.string.dashboard_battery_voltage_label), Modifier.weight(1f),
            alertColor(state.voltage12vStatus), { links.open(DashboardLink.TECH) },
        )
    }
    if (state.vehicleKind == VehicleKind.HYBRID) FuelRow(state, { links.open(DashboardLink.FUEL) })
}

/** Colour only when something needs attention; a healthy value stays plain. */
@Composable
private fun alertColor(status: String): Color? = when (status) {
    "critical" -> BydTheme.colors.socRed
    "warning" -> BydTheme.colors.socYellow
    else -> null
}

@Composable
private fun FuelRow(state: DashboardUiState, onClick: () -> Unit) {
    val percent = state.fuelPercent
    val liters = FuelTankMath.estimate(percent, state.fuelTankLiters)?.remainingLiters
    val text = when {
        percent == null -> "—"
        liters != null -> stringResource(R.string.dashboard_fuel_compact_with_liters, percent, liters)
        else -> "$percent%"
    }
    PanelRow(
        stringResource(R.string.dashboard_fuel_popup_tank),
        text,
        state.fuelRangeKm?.let { "$it ${stringResource(R.string.dashboard_unit_km)}" },
        onClick = onClick,
    )
}

/** TRIP counter kilometres: one decimal, like the details dialog. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CounterRow(label: Int, ui: TripCounterUi?, onClick: () -> Unit, onLongClick: () -> Unit) {
    PanelRow(
        stringResource(label),
        formatTripCounterKm(ui?.km) + " " + stringResource(R.string.dashboard_unit_km),
        stringResource(R.string.dashboard_trip_kwh_value, "%.1f".format(ui?.kwh ?: 0.0)),
        onClick = onClick,
        onLongClick = onLongClick,
    )
}

@Composable
private fun InsightRow(state: DashboardUiState, onClick: () -> Unit) {
    val title = state.insightTitle ?: return
    PanelRow(title, "", state.insightSummary, alertColor(state.effectiveInsightTone), onClick = onClick)
}

@Composable
private fun LatestTrips(state: DashboardUiState, links: DashboardLinks) {
    PanelTitle(stringResource(R.string.dashboard_recent_trips_title))
    if (state.recentTrips.isEmpty()) {
        Text(stringResource(R.string.dashboard_empty_no_trips), color = BydTheme.colors.textSecondary, fontSize = 16.sp)
    }
    val pattern = stringResource(R.string.trip_row_date_pattern)
    state.recentTrips.take(LATEST_TRIPS).forEach { trip ->
        PanelRow(
            formatDateTime(trip.startTs, pattern),
            trip.distanceKm?.let { stringResource(R.string.dashboard_stat_km_value, it) } ?: "—",
            trip.kwhPer100km?.let { stringResource(R.string.dashboard_trip_avg_value, "%.1f".format(it)) },
        ) { links.trip(trip) }
    }
}
