package com.bydmate.app.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bydmate.app.R
import com.bydmate.app.data.car.EgyptCar
import com.bydmate.app.data.car.EgyptCarSource
import com.bydmate.app.data.car.EgyptCars
import com.bydmate.app.domain.cost.EgyptTariffs
import com.bydmate.app.ui.theme.BydTheme
import com.bydmate.app.ui.theme.ScaledDialogContent

/** Keeps "351–650 · 2.18" in reading order inside right-to-left text. */
private fun ltr(text: String): String = "\u2066$text\u2069"

private fun EgyptCar.label(): String = ltr("$name · $batteryKwh kWh")

/** Dropdown of the cars sold in Egypt; picking one hands over its battery size. */
@Composable
internal fun CarModelPicker(
    selected: EgyptCar?,
    onSelect: (EgyptCar) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = BydTheme.colors
    var expanded by remember { mutableStateOf(false) }
    var fieldWidthPx by remember { mutableStateOf(0) }
    val fieldWidth = with(LocalDensity.current) { fieldWidthPx.toDp() }
    val shape = RoundedCornerShape(10.dp)

    Box(modifier = modifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .onSizeChanged { fieldWidthPx = it.width }
                .heightIn(min = 48.dp)
                .clip(shape)
                .background(colors.cardSurface)
                .border(1.dp, if (expanded) colors.accentGreen else colors.cardBorder, shape)
                .clickable { expanded = true }
                .padding(start = 12.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = selected?.label() ?: stringResource(R.string.car_model_choose),
                color = if (selected == null) colors.textSecondary else colors.textPrimary,
                fontSize = 15.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Icon(
                imageVector = Icons.Outlined.KeyboardArrowDown,
                contentDescription = null,
                tint = colors.textSecondary,
                modifier = Modifier.size(24.dp),
            )
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            containerColor = colors.cardSurfaceElevated,
            modifier = Modifier.heightIn(max = 330.dp).widthIn(min = fieldWidth),
        ) {
            ScaledDialogContent {
                CarGroup(R.string.car_model_group_official, EgyptCarSource.OFFICIAL, selected) {
                    expanded = false
                    onSelect(it)
                }
                CarGroup(R.string.car_model_group_imported, EgyptCarSource.IMPORTED, selected) {
                    expanded = false
                    onSelect(it)
                }
            }
        }
    }
}

@Composable
private fun CarGroup(title: Int, source: EgyptCarSource, selected: EgyptCar?, onSelect: (EgyptCar) -> Unit) {
    val colors = BydTheme.colors
    Text(
        stringResource(title),
        color = colors.textMuted,
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
    )
    EgyptCars.ALL.filter { it.source == source }.forEach { car ->
        val isSelected = car == selected
        DropdownMenuItem(
            text = {
                Text(
                    car.label(),
                    color = if (isSelected) colors.accentGreen else colors.textPrimary,
                    fontSize = 15.sp,
                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                )
            },
            onClick = { onSelect(car) },
            modifier = Modifier.heightIn(min = 48.dp),
        )
    }
}

/** Household price steps as chips: the driver knows the step from the electricity bill. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun EgyptHomeTierChips(
    currentRate: Double?,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = BydTheme.colors
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(stringResource(R.string.egypt_home_tiers_label), color = colors.textSecondary, fontSize = 13.sp)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            EgyptTariffs.HOME_TIERS.forEach { tier ->
                val selected = currentRate == tier.rate.toDouble()
                Box(
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (selected) colors.accentGreen else colors.cardSurfaceElevated)
                        .clickable { onSelect(tier.rate) }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        ltr("${tier.range} · ${tier.rate}"),
                        color = if (selected) colors.onAccent else colors.textSecondary,
                        fontSize = 12.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    )
                }
            }
        }
        Text(stringResource(R.string.egypt_home_tiers_hint), color = colors.textMuted, fontSize = 11.sp)
    }
}

/** ", public AC 3.97" for a period summary; empty when the period has no public price. */
@Composable
internal fun publicAcSuffix(rate: Double?): String =
    if (rate == null) "" else stringResource(R.string.settings_tariff_public_ac_suffix, "%.2f".format(rate))
