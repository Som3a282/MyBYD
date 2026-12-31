package com.bydmate.app.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bydmate.app.R
import com.bydmate.app.data.car.CarColour
import com.bydmate.app.data.car.CarPictures
import com.bydmate.app.data.car.DashboardBgMode
import com.bydmate.app.data.car.model3d.LiveCarChoice
import com.bydmate.app.data.car.model3d.LiveCarState
import com.bydmate.app.ui.components.BydSegmentedChip
import com.bydmate.app.ui.dashboard.CarPictureView
import com.bydmate.app.ui.theme.BydTheme

/** The picked car as the dashboard will show it, with its colours when there is more than one. */
@Composable
internal fun CarPicturePreview(vm: AppearanceViewModel) {
    val state by vm.bgState.collectAsStateWithLifecycle()
    val car = state.shownCarId ?: return
    CarPictureView(
        bg = state.copy(mode = DashboardBgMode.AUTO).resolvedVisual(),
        status = state.pictureStatus,
        onRetry = vm::retryCarPicture,
        modifier = Modifier.fillMaxWidth().height(200.dp),
    )
    val colours = CarPictures.coloursFor(car)
    if (colours.size < 2) return
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.car_colour_label), color = BydTheme.colors.textPrimary, fontSize = 16.sp, modifier = Modifier.weight(1f))
        colours.forEach { colour ->
            BydSegmentedChip(
                label = stringResource(colourName(colour)),
                selected = state.picture?.colour == colour,
                onClick = { vm.setCarColour(colour) },
            )
        }
    }
    LiveCarRow()
}

/** Turns the 3D car on and off, and says so when this car has none. */
@Composable
private fun LiveCarRow() {
    val context = LocalContext.current
    val choice = remember { LiveCarChoice.get(context) }
    val wanted by choice.wanted.collectAsStateWithLifecycle()
    val state by choice.state.collectAsStateWithLifecycle()
    SettingToggleRow(
        title = stringResource(R.string.settings_live_car_title),
        traceId = "live_car",
        description = stringResource(
            if (wanted && state == LiveCarState.FAILED) R.string.settings_live_car_failed else R.string.settings_live_car_description,
        ),
        checked = wanted,
        onCheckedChange = choice::setWanted,
    )
}

private fun colourName(colour: CarColour): Int = when (colour) {
    CarColour.SAND -> R.string.car_colour_sand
    CarColour.WHITE -> R.string.car_colour_white
    CarColour.GREY -> R.string.car_colour_grey
}
