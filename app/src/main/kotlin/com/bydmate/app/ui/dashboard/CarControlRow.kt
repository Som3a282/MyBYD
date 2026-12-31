package com.bydmate.app.ui.dashboard

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AcUnit
import androidx.compose.material.icons.outlined.Flip
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.RollerShades
import androidx.compose.material.icons.outlined.Window
import androidx.compose.material.icons.outlined.WorkOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bydmate.app.R
import com.bydmate.app.data.vehicle.RoofShade
import com.bydmate.app.ui.components.BydBackButton
import com.bydmate.app.ui.components.BydPrimaryButton
import com.bydmate.app.ui.components.BydSecondaryButton
import com.bydmate.app.ui.theme.BydTheme

private val ControlRowHeight = 128.dp

/** One quiet line between the car and its buttons: what was just sent, or why the car refused. */
@Composable
internal fun CommandLine(command: CarCommand?) {
    val colors = BydTheme.colors
    val error = command?.error
    val text = when {
        command == null -> ""
        error != null -> error.ifBlank { stringResource(R.string.auto_err_failed) }
        command.running -> stringResource(R.string.car_command_running)
        else -> stringResource(R.string.car_command_sent)
    }
    Text(
        text,
        color = if (error != null) colors.socYellow else colors.textSecondary,
        fontSize = 15.sp,
        textAlign = TextAlign.Center,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.fillMaxWidth().heightIn(min = 24.dp),
    )
}

@Composable
internal fun ControlRow(car: CarStatus, controls: CarControlsUi, actions: CarHeroActions) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = ControlRowHeight),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        when (val panel = controls.panel) {
            CarPanel.Climate -> ClimatePanel(car, controls.targetTemp ?: car.acTemp, actions)
            CarPanel.Buttons -> CarControl.entries.forEach { ControlButton(it, car) { actions.onControl(it) } }
            is CarPanel.Choices -> {
                BydBackButton(actions.onBack)
                Text(controlName(panel.control), color = BydTheme.colors.textPrimary, fontSize = 18.sp, modifier = Modifier.padding(horizontal = 8.dp))
                actionsFor(panel.control, car).forEach { action ->
                    ChoiceButton(stringResource(action.label)) { actions.onAction(action) }
                }
            }
            is CarPanel.Confirm -> {
                Text(
                    stringResource(panel.action.confirm ?: panel.action.label),
                    color = BydTheme.colors.textPrimary,
                    fontSize = 20.sp,
                    modifier = Modifier.weight(1f),
                )
                BydSecondaryButton(stringResource(R.string.settings_cancel_button), actions.onBack, Modifier.heightIn(min = 56.dp))
                BydPrimaryButton(stringResource(panel.action.label), { actions.onAction(panel.action) }, Modifier.heightIn(min = 56.dp))
            }
        }
    }
}

/** One choice; a long name takes a second line rather than losing its end. */
@Composable
internal fun RowScope.ChoiceButton(label: String, onClick: () -> Unit) {
    val colors = BydTheme.colors
    Box(
        Modifier.weight(1f).heightIn(min = 56.dp).clip(CircleShape).background(colors.cardSurfaceElevated)
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 12.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = colors.textPrimary, fontSize = 16.sp, lineHeight = 20.sp, maxLines = 2, textAlign = TextAlign.Center)
    }
}

@Composable
private fun RowScope.ControlButton(control: CarControl, car: CarStatus, onClick: () -> Unit) {
    val colors = BydTheme.colors
    val enabled = actionsFor(control, car).isNotEmpty()
    val attention = needsAttention(control, car)
    Column(
        modifier = Modifier
            .weight(1f)
            .clip(RoundedCornerShape(16.dp))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .alpha(if (enabled) 1f else 0.4f)
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.size(56.dp).background(if (attention) colors.selectedFill else colors.cardSurfaceElevated, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(controlIcon(control, car), null, tint = if (attention) colors.onSelected else colors.textPrimary, modifier = Modifier.size(26.dp))
        }
        Text(controlName(control), color = colors.textPrimary, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
        Text(controlState(control, car), color = colors.textSecondary, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Light circle for what is open, unlocked or running, so a glance shows what is not at rest. */
private fun needsAttention(control: CarControl, car: CarStatus): Boolean = when (control) {
    CarControl.LOCKS -> car.locked == false
    CarControl.WINDOWS -> (car.openWindows ?: 0) > 0
    CarControl.ROOF -> false
    CarControl.TRUNK -> car.trunk == Hatch.OPEN || car.trunk == Hatch.MOVING
    CarControl.MIRRORS -> car.mirrorsFolded == true
    CarControl.CLIMATE -> car.climateOn == true
}

private fun controlIcon(control: CarControl, car: CarStatus): ImageVector = when (control) {
    CarControl.LOCKS -> if (car.locked == false) Icons.Outlined.LockOpen else Icons.Outlined.Lock
    CarControl.WINDOWS -> Icons.Outlined.Window
    CarControl.ROOF -> Icons.Outlined.RollerShades
    CarControl.TRUNK -> Icons.Outlined.WorkOutline
    CarControl.MIRRORS -> Icons.Outlined.Flip
    CarControl.CLIMATE -> Icons.Outlined.AcUnit
}

@Composable
private fun controlName(control: CarControl): String = stringResource(
    when (control) {
        CarControl.LOCKS -> R.string.car_control_doors
        CarControl.WINDOWS -> R.string.car_control_windows
        CarControl.ROOF -> if (RoofShade.hasNoSunroof()) R.string.car_control_sunshade else R.string.toggle_target_sunroof
        CarControl.TRUNK -> R.string.car_control_trunk
        CarControl.MIRRORS -> R.string.car_control_mirrors
        CarControl.CLIMATE -> R.string.toggle_target_climate
    },
)

@Composable
private fun controlState(control: CarControl, car: CarStatus): String = when (control) {
    CarControl.LOCKS -> flag(car.locked, R.string.car_state_locked, R.string.car_state_unlocked)
    CarControl.WINDOWS -> flag(car.openWindows?.let { it > 0 }, R.string.car_state_open, R.string.car_state_closed)
    CarControl.ROOF -> if (car.connected) stringResource(R.string.car_state_choose) else "—"
    CarControl.TRUNK -> when (car.trunk) {
        Hatch.MOVING -> stringResource(R.string.car_state_moving)
        else -> flag(car.trunk?.let { it == Hatch.OPEN }, R.string.car_state_open, R.string.car_state_closed)
    }
    CarControl.MIRRORS -> flag(car.mirrorsFolded, R.string.car_state_folded, R.string.car_state_open)
    CarControl.CLIMATE -> car.acTemp?.takeIf { car.climateOn == true }?.let { "$it°" }
        ?: flag(car.climateOn, R.string.car_state_on, R.string.car_state_off)
}

@Composable
private fun flag(value: Boolean?, @StringRes yes: Int, @StringRes no: Int): String = when (value) {
    true -> stringResource(yes)
    false -> stringResource(no)
    null -> "—"
}
