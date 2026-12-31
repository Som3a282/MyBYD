package com.bydmate.app.ui.charges

import com.bydmate.app.ui.components.FilterTrays
import com.bydmate.app.ui.components.ListWithPanel
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bydmate.app.R
import com.bydmate.app.ui.components.BydCapsuleTab
import com.bydmate.app.ui.components.BydCapsuleTray
import com.bydmate.app.ui.components.BydPrimaryButton
import com.bydmate.app.ui.components.GroupRow
import com.bydmate.app.data.local.entity.ChargeEntity
import com.bydmate.app.ui.theme.BydTheme
import androidx.compose.ui.graphics.PathEffect
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val CHARGE_TIME_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm", Locale.US)

private val CHARGE_PERIODS = listOf(
    ChargesPeriod.TODAY to R.string.dashboard_period_day,
    ChargesPeriod.WEEK to R.string.dashboard_period_week,
    ChargesPeriod.MONTH to R.string.dashboard_period_month,
    ChargesPeriod.YEAR to R.string.dashboard_period_year,
    ChargesPeriod.ALL to R.string.dashboard_period_all,
)

@Composable
fun ChargesScreen(
    pendingPeriod: ChargesPeriod? = null,
    onConsumePendingPeriod: () -> Unit = {},
    viewModel: ChargesViewModel = hiltViewModel(),
    place: ChargePlaceViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val colors = BydTheme.colors

    LaunchedEffect(Unit) { viewModel.refreshPricing() }
    LaunchedEffect(pendingPeriod) {
        if (pendingPeriod != null) {
            viewModel.setPeriod(pendingPeriod)
            onConsumePendingPeriod()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.navyDark)
            .padding(horizontal = 24.dp, vertical = 12.dp)
    ) {
        if (!state.initialAutoserviceCheckDone) {
            Box(modifier = Modifier.fillMaxSize())
            return@Column
        }

        if (state.autoserviceAllSentinel) {
            SentinelEmptyState()
            return@Column
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FilterTrays(Modifier.weight(1f)) {
                BydCapsuleTray {
                    CHARGE_PERIODS.forEach { (period, label) ->
                        BydCapsuleTab(stringResource(label), state.period == period, { viewModel.setPeriod(period) })
                    }
                }
                BydCapsuleTray {
                    BydCapsuleTab(stringResource(R.string.charges_filter_all), state.typeFilter == ChargeTypeFilter.ALL, { viewModel.setTypeFilter(ChargeTypeFilter.ALL) })
                    BydCapsuleTab("AC", state.typeFilter == ChargeTypeFilter.AC, { viewModel.setTypeFilter(ChargeTypeFilter.AC) })
                    BydCapsuleTab("DC", state.typeFilter == ChargeTypeFilter.DC, { viewModel.setTypeFilter(ChargeTypeFilter.DC) })
                }
            }
            BydPrimaryButton(stringResource(R.string.charges_add_button), viewModel::onCreateNewCharge)
        }

        ChargePlaceNotice(place, onAnswered = viewModel::reload)
        Spacer(modifier = Modifier.height(8.dp))

        ListWithPanel(list = { listModifier ->
            if (state.months.isEmpty()) {
                Column(
                    modifier = listModifier,
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        stringResource(R.string.charges_empty),
                        color = colors.textSecondary,
                        fontSize = 15.sp
                    )
                }
            } else {
                LazyColumn(
                    modifier = listModifier,
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    for (month in state.months) {
                        item(key = "month_${month.yearMonth}", contentType = "month") {
                            ChargesMonthHeader(
                                month = month,
                                expanded = month.yearMonth in state.expandedMonths,
                                currencySymbol = state.currencySymbol,
                                onClick = { viewModel.toggleMonth(month.yearMonth) }
                            )
                        }
                        if (month.yearMonth in state.expandedMonths) {
                            for (day in month.days) {
                                item(key = "day_${month.yearMonth}_${day.date}", contentType = "day") {
                                    ChargesDayHeader(
                                        day = day,
                                        expanded = day.date in state.expandedDays,
                                        currencySymbol = state.currencySymbol,
                                        onClick = { viewModel.toggleDay(day.date) }
                                    )
                                }
                                if (day.date in state.expandedDays) {
                                    item(key = "cheader_${month.yearMonth}_${day.date}", contentType = "header") {
                                        ChargesColumnHeaders(currencySymbol = state.currencySymbol)
                                    }
                                    for (charge in day.charges) {
                                        item(key = "charge_${charge.id}", contentType = "charge") {
                                            ChargeRow(
                                                charge = charge,
                                                currencySymbol = state.currencySymbol,
                                                onLongClick = { viewModel.onLongPressCharge(charge) }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }, panel = { ChargesStatsPanel(state, it) })

        state.selectedChargeForAction?.let { charge ->
            ChargeActionDialog(
                charge = charge,
                onDismiss = { viewModel.onDismissActionSheet() },
                onEdit = { viewModel.onEditCharge() },
                onDeletePrompt = { viewModel.onConfirmDeletePrompt() },
            )
        }
        state.editingCharge?.let { charge ->
            ChargeEditDialog(
                charge = charge,
                schedule = state.tariffSchedule,
                batteryCapacityKwh = state.effectiveCapacityKwh,
                currencySymbol = state.currencySymbol,
                onDismiss = { viewModel.onDismissEdit() },
                onSave = { viewModel.onSaveEdit(it); place.settle(it.startTs) },
            )
        }
        state.deleteConfirmCharge?.let { charge ->
            AppAlertDialog(
                onDismissRequest = { viewModel.onDismissDeleteConfirm() },
                title = { Text(stringResource(R.string.charges_delete_dialog_title), color = colors.textPrimary) },
                text = {
                    Text(
                        stringResource(R.string.charges_delete_dialog_text, charge.kwhCharged?.let { "%.1f".format(it) } ?: "-"),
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
}

@Composable
private fun ChargeActionDialog(
    charge: ChargeEntity,
    onDismiss: () -> Unit,
    onEdit: () -> Unit,
    onDeletePrompt: () -> Unit,
) {
    val colors = BydTheme.colors
    AppAlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.cardSurface,
        title = {
            Text(
                "${charge.type ?: "—"} • ${charge.kwhCharged?.let { "%.1f".format(it) } ?: "—"} кВт·ч",
                color = colors.textPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onEdit)
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(stringResource(R.string.charges_action_edit), color = colors.textPrimary, fontSize = 16.sp)
                }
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

// ─── Fallback states ──────────────────────────────────────────────────────────

@Composable
private fun SentinelEmptyState() {
    val colors = BydTheme.colors
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Box(
            modifier = Modifier
                .background(colors.cardSurface, RoundedCornerShape(12.dp))
                .border(1.dp, colors.cardBorder, RoundedCornerShape(12.dp))
                .padding(horizontal = 32.dp, vertical = 60.dp)
        ) {
            Text(
                text = stringResource(R.string.charges_sentinel_empty_text),
                color = colors.textSecondary,
                fontSize = 15.sp,
                textAlign = TextAlign.Center,
                lineHeight = 20.sp
            )
        }
    }
}

// ─── List components ──────────────────────────────────────────────────────────

@Composable
private fun ChargesMonthHeader(
    month: ChargesMonthGroup,
    expanded: Boolean,
    currencySymbol: String,
    onClick: () -> Unit
) {
    val colors = BydTheme.colors
    GroupRow(month.label, main = true, expanded = expanded, onClick = onClick) {
        Text("${month.sessionCount}", color = colors.textSecondary, fontSize = 16.sp, textAlign = TextAlign.End,
            modifier = Modifier.widthIn(min = 36.dp))
        Text(stringResource(R.string.trips_kwh_decimal_value, month.totalKwh), color = colors.textPrimary, fontSize = 16.sp,
            textAlign = TextAlign.End, modifier = Modifier.widthIn(min = 96.dp))
        Text("%.2f %s".format(month.totalCost, currencySymbol), color = colors.textSecondary, fontSize = 16.sp,
            textAlign = TextAlign.End, modifier = Modifier.widthIn(min = 110.dp))
    }
}

@Composable
private fun ChargesDayHeader(
    day: ChargesDayGroup,
    expanded: Boolean,
    currencySymbol: String,
    onClick: () -> Unit
) {
    val colors = BydTheme.colors
    GroupRow(day.label, main = false, expanded = expanded, onClick = onClick) {
        Text("${day.sessionCount}", color = colors.textSecondary, fontSize = 15.sp, textAlign = TextAlign.End,
            modifier = Modifier.widthIn(min = 36.dp))
        Text(stringResource(R.string.trips_kwh_decimal_value, day.totalKwh), color = colors.textPrimary, fontSize = 15.sp,
            textAlign = TextAlign.End, modifier = Modifier.widthIn(min = 96.dp))
        Text("%.2f %s".format(day.totalCost, currencySymbol), color = colors.textSecondary, fontSize = 15.sp,
            textAlign = TextAlign.End, modifier = Modifier.widthIn(min = 110.dp))
    }
}

@Composable
private fun ChargesColumnHeaders(currencySymbol: String) {
    val colors = BydTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 36.dp, end = 12.dp, top = 4.dp, bottom = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(stringResource(R.string.charges_col_time), color = colors.textMuted, fontSize = 13.sp, modifier = Modifier.weight(1.25f))
        Text("SOC", color = colors.textMuted, fontSize = 13.sp, modifier = Modifier.weight(1.1f))
        Text(stringResource(R.string.charges_col_kwh), color = colors.textMuted, fontSize = 13.sp, textAlign = TextAlign.End, modifier = Modifier.weight(0.8f))
        Text(currencySymbol.lowercase(), color = colors.textMuted, fontSize = 13.sp, textAlign = TextAlign.End, modifier = Modifier.weight(0.85f))
    }
    HorizontalDivider(
        color = colors.cardBorder.copy(alpha = 0.5f),
        thickness = 0.5.dp,
        modifier = Modifier.padding(start = 36.dp, end = 12.dp)
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ChargeRow(
    charge: ChargeEntity,
    currencySymbol: String,
    onLongClick: () -> Unit,
) {
    val colors = BydTheme.colors
    val startTime = remember(charge.startTs) {
        Instant.ofEpochMilli(charge.startTs)
            .atZone(ZoneId.systemDefault())
            .format(CHARGE_TIME_FORMATTER)
    }

    val socText = when {
        charge.socStart != null && charge.socEnd != null -> leftToRight("${charge.socStart}% → ${charge.socEnd}%")
        charge.socStart != null -> leftToRight("${charge.socStart}% → —")
        else -> "—"
    }

    val kwh = charge.kwhCharged?.let { "%.1f".format(it) } ?: "—"
    val cost = charge.cost?.let { "%.2f".format(it) } ?: "—"

    // `type` is authoritative (classifier + user override); gunState is the raw handshake
    // value, see chargeTypeLabel. The filter and the details header already use `type`.
    val typeLabel = chargeTypeLabel(type = charge.type, gunState = charge.gunState)
    val typeColor = when (typeLabel) {
        "DC" -> colors.accentOrange
        else -> colors.accentBlue
    }

    Column(
        modifier = Modifier.combinedClickable(
            onClick = { /* no-op for plain tap */ },
            onLongClick = onLongClick,
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 44.dp)
                .padding(start = 36.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Type badge + time
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1.25f)
            ) {
                Box(
                    modifier = Modifier
                        .background(colors.cardSurfaceElevated, RoundedCornerShape(4.dp))
                        .padding(horizontal = 4.dp, vertical = 2.dp)
                ) {
                    Text(
                        if (charge.acPublic && typeLabel == "AC") stringResource(R.string.charge_type_ac_public) else typeLabel,
                        color = typeColor,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    startTime,
                    color = colors.textSecondary,
                    fontSize = 13.sp,
                )
            }
            Text(
                socText,
                color = colors.textMuted,
                fontSize = 13.sp,
                modifier = Modifier.weight(1.1f)
            )
            Text(
                kwh,
                color = colors.accent,
                fontSize = 15.sp,
                textAlign = TextAlign.End,
                modifier = Modifier.weight(0.8f)
            )
            Text(
                cost,
                color = colors.textSecondary,
                fontSize = 13.sp,
                textAlign = TextAlign.End,
                modifier = Modifier.weight(0.85f)
            )
        }
        HorizontalDivider(
            color = colors.cardBorder.copy(alpha = 0.3f),
            thickness = 0.5.dp,
            modifier = Modifier.padding(start = 36.dp, end = 12.dp)
        )
    }
}

// ─── Stats panel ──────────────────────────────────────────────────────────────

/** The 12 V chart always spans at least this band, so its guides at 12.0 and 12.5 V show. */
internal const val V12_CHART_FLOOR = 12.0f
internal const val V12_CHART_CEIL = 12.8f

/**
 * [axisLabels] are drawn under the line at its two ends (first and last point); [warnGuide] and
 * [critGuide] are dashed reference lines; the overrides widen the value range past the data.
 */
@Composable
internal fun MiniLineChart(
    series: List<Float>,
    title: String,
    lineColor: Color,
    valueFormat: (Float) -> String = { "%.2f".format(it) },
    axisLabels: Pair<String, String>? = null,
    warnGuide: Float? = null,
    critGuide: Float? = null,
    yMinOverride: Float? = null,
    yMaxOverride: Float? = null,
) {
    val colors = BydTheme.colors
    val minVal = yMinOverride ?: series.min()
    val maxVal = yMaxOverride ?: series.max()
    val isFlat = maxVal - minVal < 0.005f
    val latest = series.last()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp)
    ) {
        // Title + latest value on the right.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(title, color = colors.textSecondary, fontSize = 13.sp)
            Text(
                valueFormat(latest),
                color = lineColor,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Y-axis labels: max on top, min on bottom. For a flat series we
            // collapse to one row centered vertically next to the line.
            Column(
                modifier = Modifier
                    .widthIn(min = 36.dp)
                    .heightIn(min = 60.dp),
                verticalArrangement = if (isFlat) Arrangement.Center else Arrangement.SpaceBetween,
                horizontalAlignment = Alignment.End
            ) {
                if (isFlat) {
                    Text(
                        valueFormat(latest),
                        color = colors.textMuted,
                        fontSize = 12.sp,
                    )
                } else {
                    Text(
                        valueFormat(maxVal),
                        color = colors.textMuted,
                        fontSize = 12.sp,
                    )
                    Text(
                        valueFormat(minVal),
                        color = colors.textMuted,
                        fontSize = 12.sp,
                    )
                }
            }
            Spacer(modifier = Modifier.width(6.dp))
            Spacer(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .heightIn(min = 60.dp)
                    .drawWithCache {
                        val w = size.width
                        val h = size.height
                        val pad = 4.dp.toPx()
                        val gridStroke = 0.5.dp.toPx()
                        val guideStroke = 1.dp.toPx()
                        val lineStroke = Stroke(
                            width = 2.dp.toPx(),
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round,
                        )
                        val range = maxVal - minVal
                        val lastIdx = (series.size - 1).coerceAtLeast(1)
                        val path = Path()
                        series.forEachIndexed { index, value ->
                            val x = pad + (index.toFloat() / lastIdx) * (w - pad * 2)
                            val y = if (isFlat) {
                                // Constant series: draw line at vertical center instead
                                // of pinning it to the bottom (range≈0 collapses y to h-pad).
                                h / 2f
                            } else {
                                pad + (1f - (value - minVal) / range) * (h - pad * 2)
                            }
                            if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
                        }
                        val dash = if (!isFlat) {
                            PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx()))
                        } else {
                            null
                        }
                        val guides = if (!isFlat) {
                            buildList {
                                warnGuide?.takeIf { it in minVal..maxVal }?.let { value ->
                                    val gy = pad + (1f - (value - minVal) / range) * (h - pad * 2)
                                    add(gy to colors.socYellow.copy(alpha = GUIDE_ALPHA))
                                }
                                critGuide?.takeIf { it in minVal..maxVal }?.let { value ->
                                    val gy = pad + (1f - (value - minVal) / range) * (h - pad * 2)
                                    add(gy to colors.socRed.copy(alpha = GUIDE_ALPHA))
                                }
                            }
                        } else {
                            emptyList()
                        }
                        onDrawBehind {
                            // Top + bottom grid lines so the chart has a clear frame.
                            drawLine(
                                color = colors.chartGrid,
                                start = Offset(pad, pad),
                                end = Offset(w - pad, pad),
                                strokeWidth = gridStroke,
                            )
                            drawLine(
                                color = colors.chartGrid,
                                start = Offset(pad, h - pad),
                                end = Offset(w - pad, h - pad),
                                strokeWidth = gridStroke,
                            )
                            if (dash != null) {
                                for ((gy, guideColor) in guides) {
                                    drawLine(
                                        color = guideColor,
                                        start = Offset(pad, gy),
                                        end = Offset(w - pad, gy),
                                        strokeWidth = guideStroke,
                                        pathEffect = dash,
                                    )
                                }
                            }
                            drawPath(path, lineColor, style = lineStroke)
                        }
                    }
            )
        }
        axisLabels?.let { (start, end) ->
            // Indented by the y-axis column (36 dp) plus its 6 dp gap, so the labels sit under the line.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 42.dp, top = 3.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(start, color = colors.textMuted, fontSize = 12.sp, maxLines = 1, softWrap = false)
                Text(end, color = colors.textMuted, fontSize = 12.sp, maxLines = 1, softWrap = false)
            }
        }
    }
}

private const val GUIDE_ALPHA = 0.45f

// ─── Chip ─────────────────────────────────────────────────────────────────────
