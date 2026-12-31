package com.bydmate.app.ui.dashboard

import android.graphics.Rect
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.util.lerp
import com.bydmate.app.data.car.CarModel
import com.bydmate.app.data.car.CarModelFrame
import com.bydmate.app.data.car.CarModelPictures
import com.bydmate.app.data.car.CarShape
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val CHANGE_MS = 450

/** The car with its real doors, windows and trunk; a change fades in and the view makes room for it. */
@Composable
internal fun CarModelView(model: CarModel, shape: CarShape, modifier: Modifier = Modifier) {
    val assets = LocalContext.current.assets
    var before by remember { mutableStateOf<CarModelFrame?>(null) }
    var now by remember { mutableStateOf<CarModelFrame?>(null) }
    val change = remember { Animatable(1f) }
    LaunchedEffect(model, shape) {
        val next = withContext(Dispatchers.IO) { CarModelPictures.compose(assets, model, shape) } ?: return@LaunchedEffect
        before = now
        change.snapTo(if (now == null) 1f else 0f)
        now = next
        change.animateTo(1f, tween(CHANGE_MS))
        before = null
    }
    Canvas(modifier) {
        val current = now ?: return@Canvas
        val old = before
        val t = change.value
        val together = old != null && old.fromBehind == current.fromBehind
        // The new picture covers the old one before the old one goes, so the car never turns see-through.
        if (old != null) drawCar(old, if (together) between(old.view, current.view, t) else old.view.asView(), 2f - 2f * t)
        drawCar(current, if (old != null && together) between(old.view, current.view, t) else current.view.asView(), 2f * t)
    }
}

private class View(val left: Float, val top: Float, val width: Float, val height: Float)

private fun Rect.asView() = View(left.toFloat(), top.toFloat(), width().toFloat(), height().toFloat())

private fun between(from: Rect, to: Rect, t: Float) = View(
    lerp(from.left.toFloat(), to.left.toFloat(), t),
    lerp(from.top.toFloat(), to.top.toFloat(), t),
    lerp(from.width().toFloat(), to.width().toFloat(), t),
    lerp(from.height().toFloat(), to.height().toFloat(), t),
)

/** Fits [view] into the space, standing on its lower edge; the rest of the picture may reach outside. */
private fun DrawScope.drawCar(frame: CarModelFrame, view: View, opacity: Float) {
    val zoom = minOf(size.width / view.width, size.height / view.height)
    val x = (size.width - view.width * zoom) / 2f - view.left * zoom
    val y = size.height - (view.top + view.height) * zoom
    withTransform({
        translate(x, y)
        scale(zoom, zoom, Offset.Zero)
    }) {
        drawImage(
            image = frame.bitmap.asImageBitmap(),
            dstOffset = IntOffset.Zero,
            dstSize = IntSize(frame.bitmap.width, frame.bitmap.height),
            alpha = opacity.coerceIn(0f, 1f),
            filterQuality = FilterQuality.Medium,
        )
    }
}
