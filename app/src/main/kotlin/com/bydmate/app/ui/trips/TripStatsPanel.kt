package com.bydmate.app.ui.trips

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bydmate.app.ui.components.leftToRight
import com.bydmate.app.R
import com.bydmate.app.domain.stats.changePercent
import com.bydmate.app.domain.stats.costPerKm
import com.bydmate.app.domain.stats.drivingMinutes
import com.bydmate.app.ui.components.BydCapsuleTab
import com.bydmate.app.ui.components.BydCapsuleTray
import com.bydmate.app.ui.components.StatHeadline
import com.bydmate.app.ui.components.StatLine
import com.bydmate.app.ui.components.changeNote
import com.bydmate.app.ui.theme.BydColors
import com.bydmate.app.ui.theme.BydTheme
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow

private val ChartHeight = 210.dp
private const val MINUTES_PER_HOUR = 60

/** One number with its change, the bars behind it, then what the period added up to. */
@Composable
internal fun TripStatsPanel(
    state: TripsUiState,
    bars: List<ChartBar>,
    selectedIndex: Int?,
    onMetricChange: (ChartMetric) -> Unit,
    onBarSelect: (Int?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val per100 = isPer100MetricEnabled(state.filter == TripFilter.STOPS_ONLY)
    Column(modifier.verticalScroll(rememberScrollState()).padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        BydCapsuleTray(Modifier.fillMaxWidth()) {
            BydCapsuleTab(leftToRight("/100"), state.chartMetric == ChartMetric.PER_100, { onMetricChange(ChartMetric.PER_100) }, Modifier.weight(1f), enabled = per100)
            BydCapsuleTab(stringResource(R.string.trips_chart_kwh_chip), state.chartMetric == ChartMetric.KWH, { onMetricChange(ChartMetric.KWH) }, Modifier.weight(1f))
            BydCapsuleTab(state.currencySymbol, state.chartMetric == ChartMetric.COST, { onMetricChange(ChartMetric.COST) }, Modifier.weight(1f))
        }
        val bar = selectedIndex?.let(bars::getOrNull)
        val total = metricTotal(state)
        StatHeadline(
            value = (bar?.value ?: total)?.let { "%.1f".format(it) } ?: "—",
            unit = metricUnit(state),
            note = if (bar != null) {
                stringResource(R.string.trips_chart_tooltip_count, bar.label, bar.tripCount)
            } else {
                changeNote(changePercent(total, state.previousTrips?.let { metricOf(state.chartMetric, it) }), state.period.stats)
            },
        )
        if (bars.size > 1) TripBars(bars, averageOf(state, bars), selectedIndex, onBarSelect)
        if (state.trips.isNotEmpty()) PeriodTotals(state)
    }
}

private fun metricTotal(state: TripsUiState): Double? = metricOf(state.chartMetric, state.trips)

private fun metricOf(metric: ChartMetric, trips: List<com.bydmate.app.data.local.entity.TripEntity>): Double? = when (metric) {
    ChartMetric.PER_100 -> periodKwhPer100(trips)
    ChartMetric.KWH -> trips.sumOf { it.kwhConsumed ?: 0.0 }
    ChartMetric.COST -> trips.sumOf { it.cost ?: 0.0 }
}

private fun averageOf(state: TripsUiState, bars: List<ChartBar>): Double =
    if (state.chartMetric == ChartMetric.PER_100) metricTotal(state) ?: 0.0 else bars.sumOf { it.value } / bars.size

@Composable
private fun metricUnit(state: TripsUiState): String = when (state.chartMetric) {
    ChartMetric.PER_100 -> stringResource(R.string.dashboard_unit_per100)
    ChartMetric.KWH -> stringResource(R.string.trips_chart_kwh_chip)
    ChartMetric.COST -> state.currencySymbol
}

@Composable
private fun PeriodTotals(state: TripsUiState) {
    val minutes = drivingMinutes(state.trips).toInt()
    Column {
        HorizontalDivider(Modifier.padding(bottom = 8.dp), color = BydTheme.colors.divider)
        StatLine(stringResource(R.string.dashboard_stat_distance), stringResource(R.string.trips_km_decimal_value, state.totalKm))
        StatLine(
            stringResource(R.string.stats_drive_time),
            stringResource(R.string.stats_hours_minutes, minutes / MINUTES_PER_HOUR, minutes % MINUTES_PER_HOUR),
        )
        StatLine(stringResource(R.string.dashboard_stat_energy), stringResource(R.string.trips_kwh_decimal_value, state.totalKwh))
        StatLine(stringResource(R.string.dashboard_stat_cost), "%.2f %s".format(state.totalCost, state.currencySymbol))
        costPerKm(state.trips)?.let {
            StatLine(stringResource(R.string.stats_cost_per_km), "%.2f %s".format(it, state.currencySymbol))
        }
    }
}

/** Time runs left to right in every language, as on any chart; a tap on a bar names it above. */
@Composable
private fun TripBars(bars: List<ChartBar>, average: Double, selectedIndex: Int?, onBarSelect: (Int?) -> Unit) {
    val colors = BydTheme.colors
    val measurer = rememberTextMeasurer()
    val averageText = stringResource(R.string.stats_average_line, "%.1f".format(average))
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Column {
            Canvas(
                Modifier.fillMaxWidth().height(ChartHeight).pointerInput(bars, selectedIndex) {
                    detectTapGestures { offset ->
                        val index = ((offset.x - axisWidth()) / ((size.width - axisWidth()) / bars.size)).toInt()
                        onBarSelect(index.takeIf { offset.x >= axisWidth() && it in bars.indices && it != selectedIndex })
                    }
                },
            ) {
                drawBars(ChartPaint(colors, measurer), bars, average, selectedIndex)
            }
            Row(Modifier.fillMaxWidth().padding(start = AxisWidth), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(bars.first().label, color = colors.textSecondary, fontSize = 14.sp)
                Text(averageText, color = colors.textSecondary, fontSize = 14.sp)
                Text(bars.last().label, color = colors.textSecondary, fontSize = 14.sp)
            }
        }
    }
}

private val AxisWidth = 40.dp

private fun androidx.compose.ui.unit.Density.axisWidth(): Float = AxisWidth.toPx()

private class ChartPaint(val colors: BydColors, val measurer: TextMeasurer)

private fun DrawScope.drawBars(paint: ChartPaint, bars: List<ChartBar>, average: Double, selectedIndex: Int?) {
    val left = axisWidth()
    val top = 10.dp.toPx()
    val bottom = size.height - 8.dp.toPx()
    val step = niceStep(bars.maxOf { it.value })
    val lines = ceil(bars.maxOf { it.value } / step).toInt().coerceAtLeast(1)
    fun y(value: Double) = bottom - (value / (step * lines) * (bottom - top)).toFloat()

    val labelStyle = TextStyle(color = paint.colors.textSecondary, fontSize = 13.sp)
    for (i in 0..lines) {
        val value = i * step
        drawLine(paint.colors.chartGrid, Offset(left, y(value)), Offset(size.width, y(value)), 1.dp.toPx())
        val label = paint.measurer.measure(if (step < 1) "%.1f".format(value) else "%.0f".format(value), labelStyle)
        drawText(label, topLeft = Offset(left - 8.dp.toPx() - label.size.width, y(value) - label.size.height / 2f))
    }
    val slot = (size.width - left) / bars.size
    val width = (slot * 0.68f).coerceAtMost(28.dp.toPx())
    val round = CornerRadius(minOf(4.dp.toPx(), width / 2f))
    bars.forEachIndexed { i, bar ->
        val x = left + slot * i + (slot - width) / 2f
        val shape = Path().apply {
            addRoundRect(RoundRect(Offset(x, y(bar.value)).let { androidx.compose.ui.geometry.Rect(it, Size(width, bottom - it.y)) }, topLeft = round, topRight = round))
        }
        drawPath(shape, paint.colors.accent, alpha = if (selectedIndex == null || selectedIndex == i) 1f else 0.4f)
    }
    drawLine(
        paint.colors.textPrimary, Offset(left, y(average)), Offset(size.width, y(average)), 1.5.dp.toPx(),
        pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 5.dp.toPx())),
    )
}

/** Grid step of 1, 2, 2.5 or 5 times a power of ten that gives about four lines up to [max]. */
internal fun niceStep(max: Double): Double {
    if (max <= 0.0) return 1.0
    val raw = max / 4
    val magnitude = 10.0.pow(floor(log10(raw)))
    return listOf(1.0, 2.0, 2.5, 5.0, 10.0).first { it * magnitude >= raw - 1e-9 } * magnitude
}
