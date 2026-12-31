package com.bydmate.app.ui.dashboard

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bydmate.app.R
import com.bydmate.app.data.nativestack.VehicleKind
import com.bydmate.app.ui.components.socColor
import com.bydmate.app.ui.theme.BydTheme

/** The car with its battery above it and its controls under it. */
@Composable
internal fun CarHero(
    state: DashboardUiState,
    car: CarStatus,
    controls: CarControlsUi,
    actions: CarHeroActions,
    modifier: Modifier = Modifier,
) {
    Column(modifier) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Column(Modifier.weight(1f)) {
                Text(
                    state.carName ?: stringResource(R.string.car_model_label),
                    color = BydTheme.colors.textPrimary,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    carSummary(car),
                    color = BydTheme.colors.textSecondary,
                    fontSize = 16.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            BatteryReadout(state, Modifier.clickable(role = Role.Button, onClick = actions.openTech))
        }
        CarPictureView(
            bg = state.dashboardBg,
            status = state.pictureStatus,
            shape = car.shape,
            onRetry = actions.retryPicture,
            modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 8.dp),
        )
        CommandLine(controls.command)
        ControlRow(car, controls, actions)
    }
}

internal class CarHeroActions(
    val openTech: () -> Unit,
    val retryPicture: () -> Unit,
    val onControl: (CarControl) -> Unit,
    val onAction: (CarAction) -> Unit,
    val onTemperature: (Int) -> Unit,
    val onBack: () -> Unit,
)

@Composable
private fun carSummary(car: CarStatus): String {
    if (!car.connected) return ""
    return listOfNotNull(
        car.locked?.let { stringResource(if (it) R.string.car_state_locked else R.string.car_state_unlocked) },
        car.openDoors?.takeIf { it > 0 }?.let { stringResource(R.string.car_doors_open, it) },
        car.openWindows?.takeIf { it > 0 }?.let { stringResource(R.string.car_windows_open, it) },
        stringResource(R.string.car_trunk_open).takeIf { car.trunk == Hatch.OPEN },
    ).joinToString(" · ")
}

@Composable
private fun BatteryReadout(state: DashboardUiState, modifier: Modifier) {
    val colors = BydTheme.colors
    val soc = state.soc
    val hybrid = state.vehicleKind == VehicleKind.HYBRID
    val range = if (hybrid) state.evRangeKm else state.estimatedRangeKm?.toInt()
    Column(modifier.width(224.dp), horizontalAlignment = Alignment.End) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (state.isCharging) {
                Icon(Icons.Outlined.Bolt, stringResource(R.string.nav_tab_charges), tint = colors.socGreen, modifier = Modifier.size(28.dp))
            }
            Text(soc?.let { "$it%" } ?: "—", color = colors.textPrimary, fontSize = 44.sp, fontWeight = FontWeight.Light)
        }
        Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(colors.barTrack)) {
            if (soc != null) {
                Box(Modifier.fillMaxWidth(soc.coerceIn(0, 100) / 100f).fillMaxHeight().background(socColor(soc, colors)))
            }
        }
        Text(
            text = (range?.toString() ?: "—") + " " + stringResource(R.string.dashboard_unit_km) + " " +
                stringResource(if (hybrid) R.string.dashboard_range_label_battery else R.string.dashboard_range_label),
            color = colors.textSecondary,
            fontSize = 16.sp,
            textAlign = TextAlign.End,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 6.dp),
        )
    }
}
