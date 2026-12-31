package com.bydmate.app.ui.dashboard

import android.graphics.BitmapFactory
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.bydmate.app.R
import com.bydmate.app.data.autoservice.AdbVerdict
import com.bydmate.app.data.local.entity.TripEntity
import com.bydmate.app.data.nativestack.VehicleKind
import com.bydmate.app.ui.components.AdbVerdictDialog
import com.bydmate.app.ui.components.AppAlertDialog
import com.bydmate.app.ui.components.BydCapsuleTab
import com.bydmate.app.ui.components.BydCapsuleTray
import com.bydmate.app.ui.charges.ChargePlaceNotice
import com.bydmate.app.ui.components.CardDetailDialog
import com.bydmate.app.ui.components.adbVerdictText
import com.bydmate.app.ui.theme.BydTheme
import kotlinx.coroutines.CancellationException

private val SidePanelWidth = 392.dp
private val HeroHeightStacked = 440.dp
private val TwoColumnMinWidth = 820.dp

/** The car, large, with its controls; beside it (under it on a narrow window) everything measured. */
@Composable
fun DashboardScreen(
    onOpenTechPanel: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenTariffPeriods: () -> Unit,
    onOpenTrips: (DashboardPeriod) -> Unit = {},
    onOpenTripDetail: (TripEntity) -> Unit = {},
    onOpenCharges: (DashboardPeriod) -> Unit = {},
    onOpenTemperature: () -> Unit = {},
    viewModel: DashboardViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var fuelExpanded by remember { mutableStateOf(false) }
    var confirmResetTrip by remember { mutableStateOf<Int?>(null) }
    DashboardLifecycle(viewModel)
    LaunchedEffect(state.vehicleKind) { if (state.vehicleKind != VehicleKind.HYBRID) fuelExpanded = false }

    val links = DashboardLinks(
        open = { link ->
            when (link) {
                DashboardLink.TECH -> onOpenTechPanel()
                DashboardLink.TRIPS -> onOpenTrips(state.period)
                DashboardLink.CHARGES -> onOpenCharges(state.period)
                DashboardLink.TEMPERATURE -> onOpenTemperature()
                DashboardLink.TARIFFS -> onOpenTariffPeriods()
                DashboardLink.FUEL -> fuelExpanded = true
                DashboardLink.INSIGHT -> viewModel.toggleInsightExpanded()
            }
        },
        trip = onOpenTripDetail,
        counter = viewModel::toggleTripExpanded,
        resetCounter = viewModel::resetTripCounter,
        period = viewModel::setPeriod,
    )
    Column(Modifier.fillMaxSize().background(BydTheme.colors.navyDark).padding(horizontal = 24.dp)) {
        ConnectionNotice(state, viewModel, onOpenSettings)
        ChargePlaceNotice(hiltViewModel(), onAnswered = viewModel::refresh)
        DashboardLayout(
            hero = { modifier -> DashboardHero(state, viewModel, onOpenTechPanel, modifier) },
            side = { DashboardSidePanel(state, links, it) },
        )
    }

    if (fuelExpanded && state.vehicleKind == VehicleKind.HYBRID) {
        FuelDetailDialog(
            state = state,
            onEditPrice = { fuelExpanded = false; onOpenTariffPeriods() },
            onDismiss = { fuelExpanded = false },
        )
    }
    if (state.insightExpanded) InsightDialog(state, viewModel)
    TripCounterDialogs(state, viewModel) { confirmResetTrip = it }
    confirmResetTrip?.let { tripNum ->
        TripResetConfirmDialog(
            tripNum = tripNum,
            onConfirm = { viewModel.resetTripCounter(tripNum); confirmResetTrip = null },
            onDismiss = { confirmResetTrip = null },
        )
    }
}

/** Refreshes on every return and stops the once-a-second live updates while the screen is hidden. */
@Composable
private fun DashboardLifecycle(viewModel: DashboardViewModel) {
    LaunchedEffect(Unit) { viewModel.loadCurrency() }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> viewModel.setScreenVisible(true)
                Lifecycle.Event.ON_STOP -> viewModel.setScreenVisible(false)
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        viewModel.setScreenVisible(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            viewModel.setScreenVisible(false)
        }
    }
    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) { viewModel.refresh() }
    }
}

@Composable
private fun DashboardLayout(
    hero: @Composable (Modifier) -> Unit,
    side: @Composable (Modifier) -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        if (maxWidth >= TwoColumnMinWidth) {
            Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(40.dp)) {
                hero(Modifier.weight(1f).fillMaxHeight().padding(top = 16.dp, bottom = 8.dp))
                Column(Modifier.width(SidePanelWidth).fillMaxHeight().verticalScroll(rememberScrollState()).padding(vertical = 16.dp)) {
                    side(Modifier)
                }
            }
        } else {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 12.dp)) {
                hero(Modifier.fillMaxWidth().height(HeroHeightStacked))
                side(Modifier.padding(top = 16.dp))
            }
        }
    }
}

@Composable
private fun DashboardHero(
    state: DashboardUiState,
    viewModel: DashboardViewModel,
    onOpenTech: () -> Unit,
    modifier: Modifier,
    controls: CarControlsViewModel = hiltViewModel(),
) {
    val car by controls.status.collectAsStateWithLifecycle()
    val ui by controls.ui.collectAsStateWithLifecycle()
    CarHero(
        state = state,
        car = car,
        controls = ui,
        actions = CarHeroActions(onOpenTech, viewModel::retryCarPicture, controls::onControl, controls::onAction, controls::onTemperature, controls::back),
        modifier = modifier,
    )
}

/** Shown only while the car link needs attention; a tap explains it or opens the settings. */
@Composable
private fun ConnectionNotice(state: DashboardUiState, viewModel: DashboardViewModel, onOpenSettings: () -> Unit) {
    val verdict = state.adbVerdict
    // The verdict the dialog was opened for; cleared when the problem goes away so the dialog
    // cannot pop up by itself the next time a verdict appears.
    var openVerdict by remember { mutableStateOf<AdbVerdict?>(null) }
    LaunchedEffect(verdict) { if (verdict == null || verdict == AdbVerdict.OK) openVerdict = null }
    val failed = verdict != null && verdict != AdbVerdict.OK
    val header = dashboardHeaderStatus(state.isServiceRunning, state.vehicleDataConnected)
    val text = when {
        state.isServiceRunning && state.adbChecking -> stringResource(R.string.adb_verdict_checking)
        state.isServiceRunning && verdict != null && failed -> adbVerdictText(verdict)
        header == DashboardHeaderStatus.DATA_OFFLINE -> stringResource(R.string.dashboard_vehicle_data_offline)
        header == DashboardHeaderStatus.OFFLINE -> stringResource(R.string.dashboard_status_offline)
        else -> null
    }
    if (text != null) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 12.dp)
                .clip(CircleShape)
                .background(BydTheme.colors.socYellowBg)
                .clickable(role = Role.Button) { if (failed) openVerdict = verdict else onOpenSettings() }
                .heightIn(min = 48.dp)
                .padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(text, color = BydTheme.colors.textPrimary, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, tint = BydTheme.colors.textSecondary)
        }
    }
    if (openVerdict != null && verdict != null && failed) {
        AdbVerdictDialog(
            verdict = verdict,
            restoreEnabled = viewModel.adbRestoreEnabled,
            restoreSupported = viewModel.adbRestoreSupported,
            onCheck = { viewModel.recheckAdb() },
            onEnableRestore = { viewModel.enableAdbRestore() },
            onOpenDiagnostics = onOpenSettings,
            onDismiss = { openVerdict = null },
        )
    }
}

@Composable
private fun InsightDialog(state: DashboardUiState, viewModel: DashboardViewModel) {
    val colors = BydTheme.colors
    val insightDialogColor = when (state.effectiveInsightTone) {
        "critical" -> colors.socRed
        "warning" -> colors.socYellow
        else -> colors.socGreen
    }
    CardDetailDialog(
        title = null,
        borderColor = insightDialogColor,
        onDismiss = { viewModel.toggleInsightExpanded() }
    ) {
        val dynamics = state.insightDynamics
        val insights = state.insightInsights
        val hasContent = dynamics.isNotEmpty() || insights.isNotEmpty()
        if (hasContent) {
            BydCapsuleTray {
                BydCapsuleTab(
                    label = stringResource(R.string.insight_period_week),
                    selected = state.insightPeriodDays == 7,
                    onClick = { viewModel.setInsightPeriod(7) },
                )
                BydCapsuleTab(
                    label = stringResource(R.string.insight_period_month),
                    selected = state.insightPeriodDays == 30,
                    onClick = { viewModel.setInsightPeriod(30) },
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            // Dynamics table
            if (dynamics.isNotEmpty()) {
                Column {
                    dynamics.forEach { metric ->
                        if (metric.section != null) {
                            Text(
                                metric.section,
                                color = colors.textMuted,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(start = 4.dp, top = 6.dp, bottom = 2.dp)
                            )
                        }
                        DynamicsRow(metric = metric)
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
            }
            // Divider
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(colors.cardBorder)
            )
            Spacer(modifier = Modifier.height(10.dp))
            // Insights as bullet points
            if (insights.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    insights.forEach { text ->
                        Row(modifier = Modifier.fillMaxWidth()) {
                            Box(
                                modifier = Modifier
                                    .padding(top = 7.dp, end = 8.dp)
                                    .size(5.dp)
                                    .background(
                                        insightDialogColor.copy(alpha = 0.5f),
                                        shape = CircleShape
                                    )
                            )
                            StyledInsightText(text = text, bulletColor = insightDialogColor)
                        }
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
            }
            // Footer
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                state.insightDate?.let {
                    Text(it, color = colors.textMuted, fontSize = 13.sp)
                }
            }
        } else {
            Text(stringResource(R.string.dashboard_insight_no_data), color = colors.textMuted, fontSize = 14.sp)
        }
    }
}

@Composable
private fun TripCounterDialogs(state: DashboardUiState, viewModel: DashboardViewModel, onAskReset: (Int) -> Unit) {
    // TRIP 1 popup
    state.trip1?.let { t ->
        if (state.trip1Expanded) TripCounterDialog(
            stringResource(R.string.dashboard_trip1_label), t, state.currencySymbol,
            mode = state.trip1AutoReset,
            onModeChange = { viewModel.setTripAutoReset(1, it) },
            onResetClick = {
                viewModel.toggleTripExpanded(1)
                onAskReset(1)
            },
        ) { viewModel.toggleTripExpanded(1) }
    }
    // TRIP 2 popup
    state.trip2?.let { t ->
        if (state.trip2Expanded) TripCounterDialog(
            stringResource(R.string.dashboard_trip2_label), t, state.currencySymbol,
            mode = state.trip2AutoReset,
            onModeChange = { viewModel.setTripAutoReset(2, it) },
            onResetClick = {
                viewModel.toggleTripExpanded(2)
                onAskReset(2)
            },
        ) { viewModel.toggleTripExpanded(2) }
    }
}

@Composable
private fun TripResetConfirmDialog(
    tripNum: Int,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = BydTheme.colors
    val tripLabel = stringResource(
        if (tripNum == 1) R.string.dashboard_trip1_label else R.string.dashboard_trip2_label
    )
    AppAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.dashboard_trip_reset_confirm_title, tripLabel)) },
        text = { Text(stringResource(R.string.dashboard_trip_reset_confirm_body, tripLabel)) },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text(
                    stringResource(R.string.dashboard_trip_reset_button),
                    color = colors.socRed,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text(
                    stringResource(R.string.settings_cancel_button),
                    color = colors.textSecondary,
                )
            }
        },
    )
}

/** Honest header status derived from service lifecycle and vehicle telemetry connectivity. */
internal enum class DashboardHeaderStatus {
    ONLINE,
    DATA_OFFLINE,
    OFFLINE,
}

internal fun dashboardHeaderStatus(
    isServiceRunning: Boolean,
    vehicleDataConnected: Boolean,
): DashboardHeaderStatus = when {
    !isServiceRunning -> DashboardHeaderStatus.OFFLINE
    vehicleDataConnected -> DashboardHeaderStatus.ONLINE
    else -> DashboardHeaderStatus.DATA_OFFLINE
}

private const val CUSTOM_BG_MAX_DIMENSION_PX = 1280

/** Power-of-two [BitmapFactory.Options.inSampleSize] capping the longest edge near [maxEdgePx]. */
internal fun computeBitmapSampleSize(width: Int, height: Int, maxEdgePx: Int = CUSTOM_BG_MAX_DIMENSION_PX): Int {
    if (width <= 0 || height <= 0 || maxEdgePx <= 0) return 1
    var sample = 1
    var halfW = width / 2
    var halfH = height / 2
    while (halfW >= maxEdgePx || halfH >= maxEdgePx) {
        sample *= 2
        halfW /= 2
        halfH /= 2
    }
    return sample
}

@Suppress("TooGenericExceptionCaught") // corrupted or huge files must degrade to null, never crash Dashboard
internal fun decodeCustomBackground(path: String): ImageBitmap? = try {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(path, bounds)
    val opts = BitmapFactory.Options().apply {
        inSampleSize = computeBitmapSampleSize(bounds.outWidth, bounds.outHeight)
    }
    BitmapFactory.decodeFile(path, opts)?.asImageBitmap()
} catch (e: CancellationException) {
    throw e
} catch (_: OutOfMemoryError) {
    null
} catch (_: Throwable) {
    null
}

/**
 * Cabin and outside temperature in the one slot the car icon already owns (#210): «22° / 8°»,
 * cabin first. Without an outside reading the slot shows the cabin alone, exactly as before,
 * so a car that does not report it loses nothing. Numbers only — the row carries no words.
 */
internal fun formatCabinOutside(inside: Int?, outside: Int?): String = when {
    inside == null && outside == null -> "—"
    outside == null -> "$inside°"
    inside == null -> "— / $outside°"
    else -> "$inside° / $outside°"
}
