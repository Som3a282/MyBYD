package com.bydmate.app.ui.trips

import com.bydmate.app.ui.components.FilterTrays
import com.bydmate.app.ui.components.ListWithPanel
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import com.bydmate.app.ui.components.leftToRight
import com.bydmate.app.ui.components.AppAlertDialog
import com.bydmate.app.ui.components.BydCapsuleTab
import com.bydmate.app.ui.components.BydSecondaryButton
import com.bydmate.app.ui.components.GroupRow
import com.bydmate.app.ui.components.BydCapsuleTray
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bydmate.app.R
import com.bydmate.app.data.local.entity.TripEntity
import com.bydmate.app.data.nativestack.VehicleKind
import com.bydmate.app.ui.components.consumptionColor
import com.bydmate.app.ui.components.formatTime
import com.bydmate.app.ui.theme.BydTheme
import java.text.SimpleDateFormat
import java.util.Date

internal fun visibleChartBars(state: TripsUiState): Pair<List<ChartBar>, Int?> =
    if (state.chartBarsMetric == state.chartMetric) {
        state.chartBars to state.selectedBarIndex
    } else {
        emptyList<ChartBar>() to null
    }

@Composable
fun TripsScreen(
    onOpenTemperature: () -> Unit = {},
    pendingPeriod: TripPeriod? = null,
    onConsumePendingPeriod: () -> Unit = {},
    pendingTrip: TripEntity? = null,
    onConsumePendingTrip: () -> Unit = {},
    viewModel: TripsViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val colors = BydTheme.colors

    LaunchedEffect(Unit) { viewModel.refreshCurrency() }
    LaunchedEffect(pendingPeriod) {
        if (pendingPeriod != null) {
            viewModel.setPeriod(pendingPeriod)
            onConsumePendingPeriod()
        }
    }
    LaunchedEffect(pendingTrip) {
        if (pendingTrip != null) {
            viewModel.selectTrip(pendingTrip)
            onConsumePendingTrip()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.navyDark)
            .padding(horizontal = 24.dp, vertical = 12.dp)
    ) {
        // Period & filter chips in recessed glass capsule trays
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FilterTrays(Modifier.weight(1f)) {
                BydCapsuleTray {
                    BydCapsuleTab(stringResource(R.string.dashboard_period_day), state.period == TripPeriod.TODAY, { viewModel.setPeriod(TripPeriod.TODAY) })
                    BydCapsuleTab(stringResource(R.string.dashboard_period_week), state.period == TripPeriod.WEEK, { viewModel.setPeriod(TripPeriod.WEEK) })
                    BydCapsuleTab(stringResource(R.string.dashboard_period_month), state.period == TripPeriod.MONTH, { viewModel.setPeriod(TripPeriod.MONTH) })
                    BydCapsuleTab(stringResource(R.string.dashboard_period_year), state.period == TripPeriod.YEAR, { viewModel.setPeriod(TripPeriod.YEAR) })
                    BydCapsuleTab(stringResource(R.string.dashboard_period_all), state.period == TripPeriod.ALL, { viewModel.setPeriod(TripPeriod.ALL) })
                }
                BydCapsuleTray {
                    BydCapsuleTab(stringResource(R.string.trips_filter_all), state.filter == TripFilter.ALL, { viewModel.setFilter(TripFilter.ALL) })
                    BydCapsuleTab(stringResource(R.string.trips_filter_trips_only), state.filter == TripFilter.TRIPS_ONLY, { viewModel.setFilter(TripFilter.TRIPS_ONLY) })
                    BydCapsuleTab(stringResource(R.string.trips_filter_stops_only), state.filter == TripFilter.STOPS_ONLY, { viewModel.setFilter(TripFilter.STOPS_ONLY) })
                }
            }
            // Opens the «Расход и температура» screen; it is not a period, so it never latches.
            BydSecondaryButton(stringResource(R.string.trips_temp_chip), onOpenTemperature)
        }

        Spacer(modifier = Modifier.height(8.dp))

        ListWithPanel(list = { listModifier ->
            if (state.months.isEmpty()) {
                Column(
                    modifier = listModifier,
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        stringResource(emptyTripsStringRes(state.period, state.hasTripsBeforeFilter)),
                        color = colors.textSecondary,
                        fontSize = 16.sp,
                        textAlign = TextAlign.Center
                    )
                }
            } else {
                val timeColWidth = rememberTimeColumnWidth()
                LazyColumn(
                    modifier = listModifier,
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    for (month in state.months) {
                        item(key = "month_${month.yearMonth}", contentType = "month") {
                            MonthHeader(
                                month = month,
                                expanded = month.yearMonth in state.expandedMonths,
                                currencySymbol = state.currencySymbol,
                                hybrid = state.vehicleKind == VehicleKind.HYBRID,
                                onClick = { viewModel.toggleMonth(month.yearMonth) }
                            )
                        }
                        if (month.yearMonth in state.expandedMonths) {
                            for (day in month.days) {
                                item(key = "day_${month.yearMonth}_${day.key}", contentType = "day") {
                                    DayHeader(
                                        day = day,
                                        expanded = day.key in state.expandedDays,
                                        currencySymbol = state.currencySymbol,
                                        hybrid = state.vehicleKind == VehicleKind.HYBRID,
                                        onClick = { viewModel.toggleDay(day.key) }
                                    )
                                }
                                if (day.key in state.expandedDays) {
                                    item(key = "header_${month.yearMonth}_${day.key}", contentType = "header") {
                                        ColumnHeaders(currencySymbol = state.currencySymbol, timeColWidth = timeColWidth,
                                            kind = state.vehicleKind)
                                    }
                                    for (trip in day.trips) {
                                        item(key = "trip_${trip.id}", contentType = "trip") {
                                            TripRow(
                                                trip = trip,
                                                currencySymbol = state.currencySymbol,
                                                timeColWidth = timeColWidth,
                                                kind = state.vehicleKind,
                                                onClick = { viewModel.selectTrip(trip) },
                                                onLongClick = { viewModel.onLongPressTrip(trip) },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }, panel = { panelModifier ->
            val (chartBars, chartSelectedIndex) = visibleChartBars(state)
            TripStatsPanel(
                // Never label bars with a newer metric than the one that produced them.
                state = state,
                bars = chartBars,
                selectedIndex = chartSelectedIndex,
                onMetricChange = { viewModel.setChartMetric(it) },
                onBarSelect = { viewModel.selectBar(it) },
                modifier = panelModifier
            )
        })
    }

    // Trip detail dialog
    state.selectedTrip?.let { trip ->
        TripDetailDialog(
            trip = trip,
            points = state.selectedTripPoints,
            currencySymbol = state.currencySymbol,
            tileSource = state.mapTileSource,
            hybrid = state.vehicleKind == VehicleKind.HYBRID,
            preparedDetail = state.selectedTripDetail,
            onDismiss = { viewModel.clearSelectedTrip() }
        )
    }

    // Long-press action dialog
    state.selectedTripForAction?.let { trip ->
        TripActionDialog(
            trip = trip,
            onDismiss = { viewModel.onDismissActionSheet() },
            onDeletePrompt = { viewModel.onConfirmDeletePrompt() },
        )
    }

    // Delete confirmation dialog
    state.deleteConfirmTrip?.let { trip ->
        AppAlertDialog(
            onDismissRequest = { viewModel.onDismissDeleteConfirm() },
            title = { Text(stringResource(R.string.trips_delete_dialog_title), color = colors.textPrimary) },
            text = {
                Text(
                    stringResource(R.string.trips_delete_dialog_text, trip.distanceKm?.let { "%.1f".format(it) } ?: "-"),
                    color = colors.textSecondary,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = { viewModel.onConfirmDelete() },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(stringResource(R.string.charges_action_delete), color = colors.socRed)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { viewModel.onDismissDeleteConfirm() },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(stringResource(R.string.settings_cancel_button), color = colors.textSecondary)
                }
            },
            containerColor = colors.cardSurface,
        )
    }
}

@Composable
private fun MonthHeader(month: MonthGroup, expanded: Boolean, currencySymbol: String, hybrid: Boolean, onClick: () -> Unit) {
    val colors = BydTheme.colors
    // Reading LocalConfiguration ties this to the app language, so the label
    // recomposes on an in-place locale switch instead of staying in the old language.
    val locale = LocalConfiguration.current.locales[0]
    val monthLabel = remember(month.yearMonth, locale) {
        SimpleDateFormat("LLLL yyyy", locale)
            .format(Date(month.days.first().trips.first().startTs))
            .replaceFirstChar { it.uppercase() }
    }
    GroupRow(monthLabel, main = true, expanded = expanded, onClick = onClick) {
        Text(stringResource(R.string.trips_km_value, month.totalKm), color = colors.textPrimary, fontSize = 16.sp,
            textAlign = TextAlign.End, maxLines = 1, modifier = Modifier.widthIn(min = 72.dp))
        Text(stringResource(R.string.trips_kwh_value, month.totalKwh), color = colors.textSecondary, fontSize = 16.sp,
            textAlign = TextAlign.End, maxLines = 1, modifier = Modifier.widthIn(min = 88.dp))
        AggregatePer100(month.avgConsumption, month.kwhPer100, month.totalLiters, month.litersKm, hybrid)
        Text("%.2f %s".format(month.totalCost, currencySymbol), color = colors.textSecondary, fontSize = 16.sp,
            textAlign = TextAlign.End, maxLines = 1, modifier = Modifier.widthIn(min = 100.dp))
    }
}

@Composable
private fun DayHeader(day: DayGroup, expanded: Boolean, currencySymbol: String, hybrid: Boolean, onClick: () -> Unit) {
    val colors = BydTheme.colors
    // See MonthHeader: format the weekday in the UI so it follows the app language.
    val locale = LocalConfiguration.current.locales[0]
    val weekday = remember(day.key, locale) {
        SimpleDateFormat("EEE", locale).format(Date(day.trips.first().startTs))
    }
    GroupRow("$weekday ${day.date}", main = false, expanded = expanded, onClick = onClick) {
        Text(stringResource(R.string.trips_km_decimal_value, day.totalKm), color = colors.textPrimary, fontSize = 15.sp,
            textAlign = TextAlign.End, maxLines = 1, modifier = Modifier.widthIn(min = 72.dp))
        Text(stringResource(R.string.trips_kwh_decimal_value, day.totalKwh), color = colors.textSecondary, fontSize = 15.sp,
            textAlign = TextAlign.End, maxLines = 1, modifier = Modifier.widthIn(min = 88.dp))
        AggregatePer100(day.avgConsumption, day.kwhPer100, day.totalLiters, day.litersKm, hybrid)
        Text("%.2f %s".format(day.totalCost, currencySymbol), color = colors.textSecondary, fontSize = 15.sp,
            textAlign = TextAlign.End, maxLines = 1, modifier = Modifier.widthIn(min = 100.dp))
    }
}

/**
 * "/100" of a day or month header. On a hybrid, a period with fuel uses [periodPer100Cell] so
 * electric and fuel consumption show side by side uncoloured over [litersKm], or litres only when
 * no trip carries kWh (#458); without fuel, today's coloured kWh/100 stays.
 */
@Composable
private fun AggregatePer100(
    avgConsumption: Double,
    kwhPer100: Double?,
    totalLiters: Double?,
    litersKm: Double?,
    hybrid: Boolean,
) {
    val colors = BydTheme.colors
    if (hybrid) {
        val cell = periodPer100Cell(kwhPer100, totalLiters, litersKm, stringResource(R.string.dashboard_unit_liters))
        if (!cell.colored) {
            Text(
                if (cell.text == "—") cell.text else "${cell.text}/100",
                color = colors.textPrimary, fontSize = 15.sp,
                textAlign = TextAlign.End,
                fontWeight = FontWeight.Medium,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(min = 80.dp),
            )
            return
        }
    }
    Text(
        "%.1f/100".format(avgConsumption),
        color = consumptionColor(avgConsumption), fontSize = 15.sp,
        textAlign = TextAlign.End,
        fontWeight = FontWeight.Medium,
        maxLines = 1, modifier = Modifier.widthIn(min = 80.dp),
    )
}

private val TimeColumnStyle = TextStyle(fontSize = 13.sp)

// The time cell must hold "HH:mm – HH:mm" on one line at every text size and font: a fixed
// dp width let the end time wrap onto a second line that maxLines = 1 dropped.
@Composable
private fun rememberTimeColumnWidth(): Dp {
    val measurer = rememberTextMeasurer()
    val style = LocalTextStyle.current.merge(TimeColumnStyle)
    val density = LocalDensity.current
    return remember(measurer, style, density) {
        val px = measurer.measure("00:00 – 00:00", style, softWrap = false).size.width
        with(density) { px.toDp() }.coerceAtLeast(96.dp)
    }
}

/** The columns grow with the text size, or "70→59" loses its end at the largest one. */
@Composable
private fun tripColumnWidths(kind: VehicleKind): List<Dp> {
    val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    return tripsColumnWidthsDp(kind).map { it.dp * scale }
}

@Composable
private fun ColumnHeaders(currencySymbol: String, timeColWidth: Dp, kind: VehicleKind) {
    val colors = BydTheme.colors
    val w = tripColumnWidths(kind)
    val hybrid = kind == VehicleKind.HYBRID
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 24.dp, end = 12.dp, top = 4.dp, bottom = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(stringResource(R.string.trips_col_time), color = colors.textMuted, fontSize = 13.sp, maxLines = 1, softWrap = false, modifier = Modifier.width(timeColWidth))
        Text(stringResource(R.string.trips_col_duration), color = colors.textMuted, fontSize = 13.sp, textAlign = TextAlign.End, maxLines = 1, softWrap = false, modifier = Modifier.width(w[0]))
        Text(stringResource(R.string.trips_col_km), color = colors.textMuted, fontSize = 13.sp, textAlign = TextAlign.End, maxLines = 1, softWrap = false, modifier = Modifier.width(w[1]))
        Text(stringResource(R.string.trips_col_soc), color = colors.textMuted, fontSize = 13.sp, textAlign = TextAlign.End, maxLines = 1, softWrap = false, modifier = Modifier.width(w[2]))
        Text(stringResource(R.string.trips_col_kwh), color = colors.textMuted, fontSize = 13.sp, textAlign = TextAlign.End, maxLines = 1, softWrap = false, modifier = Modifier.width(w[3]))
        if (hybrid) {
            Text(stringResource(R.string.dashboard_unit_liters), color = colors.textMuted, fontSize = 13.sp, textAlign = TextAlign.End,
                maxLines = 1, softWrap = false, modifier = Modifier.width(w[4]))
        }
        Text(leftToRight("/100"), color = colors.textMuted, fontSize = 13.sp, textAlign = TextAlign.End, maxLines = 1, softWrap = false, modifier = Modifier.width(w[w.size - 2]))
        Text(currencySymbol.lowercase(), color = colors.textMuted, fontSize = 13.sp, textAlign = TextAlign.End, maxLines = 1, softWrap = false, modifier = Modifier.width(w.last()))
    }
    HorizontalDivider(color = colors.cardBorder.copy(alpha = 0.5f), thickness = 0.5.dp,
        modifier = Modifier.padding(start = 24.dp, end = 12.dp))
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TripRow(
    trip: TripEntity,
    currencySymbol: String,
    timeColWidth: Dp,
    kind: VehicleKind,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val colors = BydTheme.colors
    val w = tripColumnWidths(kind)
    val hybrid = kind == VehicleKind.HYBRID
    val isStop = (trip.distanceKm ?: 0.0) == 0.0
    val time = formatTime(trip.startTs)
    val endTime = trip.endTs?.let { formatTime(it) } ?: ""
    val dist = trip.distanceKm?.let { "%.1f".format(it) } ?: "—"
    val dur = if (trip.endTs != null) formatDurationHm(trip.startTs, trip.endTs) else "—"
    val kwh = trip.kwhConsumed?.let { "%.1f".format(it) } ?: "—"
    val per100 = trip.kwhPer100km?.let { "%.1f".format(it) } ?: "—"
    val cost = trip.cost?.let { "%.2f".format(it) } ?: "—"
    val consColor = trip.kwhPer100km?.let { consumptionColor(it) } ?: colors.textSecondary
    val hasSoc = !isStop && trip.socStart != null && trip.socEnd != null
    val socText = if (hasSoc) leftToRight("${trip.socStart}→${trip.socEnd}") else "—"

    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .combinedClickable(onClick = onClick, onLongClick = onLongClick)
                .padding(start = 24.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Time range
            Text(
                "$time – $endTime",
                color = if (isStop) colors.textMuted else colors.textSecondary,
                fontSize = TimeColumnStyle.fontSize, fontFamily = TimeColumnStyle.fontFamily,
                maxLines = 1,
                modifier = Modifier.width(timeColWidth)
            )
            // Duration (compact H:MM, language-neutral so it never wraps the cell)
            Text(dur, color = if (isStop) colors.textMuted else colors.textSecondary,
                fontSize = 13.sp,
                maxLines = 1,
                textAlign = TextAlign.End, modifier = Modifier.width(w[0]))
            // Distance
            Text(
                if (isStop) "0.0" else dist,
                color = if (isStop) colors.textMuted else colors.textPrimary,
                fontSize = 15.sp,
                fontWeight = if (!isStop) FontWeight.Medium else FontWeight.Normal,
                textAlign = TextAlign.End,
                modifier = Modifier.width(w[1])
            )
            // SOC start→end (— when no session bookmark matched, or this is a stop)
            Text(
                socText,
                color = if (hasSoc) colors.textSecondary else colors.textMuted,
                fontSize = 14.sp,
                maxLines = 1,
                textAlign = TextAlign.End,
                modifier = Modifier.width(w[2])
            )
            // kWh
            Text(kwh, color = if (isStop) colors.textMuted else colors.textSecondary,
                fontSize = 15.sp,
                textAlign = TextAlign.End, modifier = Modifier.width(w[3]))
            if (hybrid) {
                HybridTripCells(trip, isStop, litersWidth = w[4], per100Width = w[5])
            } else {
                // /100
                Text(
                    if (isStop) "—" else per100,
                    color = if (isStop) colors.textMuted else consColor,
                    fontSize = 15.sp,
                    fontWeight = if (!isStop) FontWeight.Medium else FontWeight.Normal,
                    textAlign = TextAlign.End,
                    modifier = Modifier.width(w[4])
                )
            }
            // Cost (currency code is shown in day/month headers)
            Text(
                cost,
                color = if (isStop) colors.textMuted else colors.textSecondary,
                fontSize = 13.sp,
                textAlign = TextAlign.End,
                modifier = Modifier.width(w.last())
            )
        }
        HorizontalDivider(color = colors.cardBorder.copy(alpha = 0.3f), thickness = 0.5.dp,
            modifier = Modifier.padding(start = 24.dp, end = 12.dp))
    }
}

/** DM-i: the «л» cell and the «/100» cell with the litre rule ([per100Cell]). */
@Composable
private fun HybridTripCells(trip: TripEntity, isStop: Boolean, litersWidth: Dp, per100Width: Dp) {
    val colors = BydTheme.colors
    val liters = trip.fuelLiters
    val burned = liters != null && liters > 0.0
    Text(
        litersCell(liters),
        color = if (burned) colors.accentOrange else colors.textMuted,
        fontSize = 15.sp,
        maxLines = 1, overflow = TextOverflow.Ellipsis,
        textAlign = TextAlign.End, modifier = Modifier.width(litersWidth)
    )
    val per100 = trip.kwhPer100km
    val cell = per100Cell(per100, liters, trip.distanceKm, stringResource(R.string.dashboard_unit_liters))
    Text(
        if (isStop) "—" else cell.text,
        color = when {
            isStop -> colors.textMuted
            cell.colored && per100 != null -> consumptionColor(per100)
            burned -> colors.textPrimary
            else -> colors.textSecondary
        },
        fontSize = 15.sp,
        fontWeight = if (!isStop) FontWeight.Medium else FontWeight.Normal,
        maxLines = 1, overflow = TextOverflow.Ellipsis,
        textAlign = TextAlign.End,
        modifier = Modifier.width(per100Width)
    )
}

@Composable
private fun TripActionDialog(
    trip: TripEntity,
    onDismiss: () -> Unit,
    onDeletePrompt: () -> Unit,
) {
    val colors = BydTheme.colors
    AppAlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.cardSurface,
        title = {
            Text(
                "${formatTime(trip.startTs)} • ${trip.distanceKm?.let { "%.1f".format(it) } ?: "-"} ${stringResource(R.string.trips_col_km)}",
                color = colors.textPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
            )
        },
        text = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onDeletePrompt)
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stringResource(R.string.charges_action_delete), color = colors.socRed, fontSize = 16.sp)
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text(stringResource(R.string.settings_cancel_button), color = colors.textSecondary)
            }
        },
    )
}

// Trip-list duration as compact H:MM (e.g. 1:40, 0:34). Language-neutral and
// narrow enough to fit the "длит." column without wrapping; the trip detail
// dialog keeps the full localized "1 ч 40 мин" form via components.formatDuration.
private fun formatDurationHm(startTs: Long, endTs: Long): String {
    val totalMin = ((endTs - startTs) / 60_000L).coerceAtLeast(0L)
    val hours = totalMin / 60
    val minutes = totalMin % 60
    return "%d:%02d".format(hours, minutes)
}

/** Returns whether the `/100` consumption metric tab is meaningful for the current filter. */
internal fun isPer100MetricEnabled(stopsOnly: Boolean): Boolean = !stopsOnly
