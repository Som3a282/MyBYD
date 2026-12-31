package com.bydmate.app.ui.dashboard

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Remove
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
import com.bydmate.app.ui.components.BydBackButton
import com.bydmate.app.ui.theme.BydTheme

/** The set temperature between its two steps, then on or off. A new temperature also starts the climate. */
@Composable
internal fun RowScope.ClimatePanel(car: CarStatus, temp: Int?, actions: CarHeroActions) {
    val colors = BydTheme.colors
    BydBackButton(actions.onBack)
    TempStep(Icons.Outlined.Remove, R.string.car_temp_lower, temp != null && temp > CABIN_TEMPS.first) { actions.onTemperature(-1) }
    Text(
        temp?.let { "$it°" } ?: "—",
        color = colors.textPrimary,
        fontSize = 34.sp,
        maxLines = 1,
        textAlign = TextAlign.Center,
        modifier = Modifier.widthIn(min = 92.dp),
    )
    TempStep(Icons.Outlined.Add, R.string.car_temp_raise, temp != null && temp < CABIN_TEMPS.last) { actions.onTemperature(1) }
    Text(
        stringResource(R.string.car_temp_note),
        color = colors.textSecondary,
        fontSize = 14.sp,
        lineHeight = 18.sp,
        maxLines = 3,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
    )
    actionsFor(CarControl.CLIMATE, car).forEach { action ->
        ChoiceButton(stringResource(action.label)) { actions.onAction(action) }
    }
}

@Composable
private fun TempStep(icon: ImageVector, @StringRes label: Int, enabled: Boolean, onClick: () -> Unit) {
    val colors = BydTheme.colors
    Box(
        Modifier.size(64.dp).alpha(if (enabled) 1f else 0.4f).clip(CircleShape).background(colors.cardSurfaceElevated)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, stringResource(label), tint = colors.textPrimary, modifier = Modifier.size(28.dp))
    }
}
