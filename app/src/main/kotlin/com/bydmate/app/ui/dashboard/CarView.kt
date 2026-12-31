package com.bydmate.app.ui.dashboard

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bydmate.app.data.car.CarModel
import com.bydmate.app.data.car.CarShape
import com.bydmate.app.data.car.model3d.CarMeshSource
import com.bydmate.app.data.car.model3d.LiveCarChoice
import com.bydmate.app.data.car.model3d.LiveCarState
import com.bydmate.app.ui.dashboard.car3d.LiveCarView
import kotlinx.coroutines.delay

private const val PICTURES_OUT_MS = 250

/** A car that was drawn before is back this soon; showing a picture first would only flicker. */
private const val PATIENCE_MS = 1500L

/** The car in 3D where BYD's own model is on board, else, and until it is ready, its pictures. */
@Composable
internal fun CarView(model: CarModel, shape: CarShape, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val choice = remember { LiveCarChoice.get(context) }
    val wanted by choice.wanted.collectAsStateWithLifecycle()
    val state by choice.state.collectAsStateWithLifecycle()
    val live = wanted && state != LiveCarState.FAILED
    var shown by remember(live) { mutableStateOf(false) }
    var patient by remember(live) { mutableStateOf(live && CarMeshSource(context).kept) }
    LaunchedEffect(live) {
        delay(PATIENCE_MS)
        patient = false
    }
    val pictures by animateFloatAsState(if (shown) 0f else 1f, tween(PICTURES_OUT_MS), label = "pictures")
    Box(modifier) {
        if (!patient && pictures > 0f) CarModelView(model, shape, Modifier.fillMaxSize().alpha(pictures))
        if (live) {
            LiveCarView(model.colour, shape, { shown = true }, { shown = false }, Modifier.fillMaxSize())
        }
    }
}
