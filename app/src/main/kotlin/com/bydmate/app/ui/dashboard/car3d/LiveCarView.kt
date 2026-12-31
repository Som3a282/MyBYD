package com.bydmate.app.ui.dashboard.car3d

import android.content.Context
import android.graphics.SurfaceTexture
import android.view.TextureView
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.viewinterop.AndroidView
import com.bydmate.app.data.car.CarShape

private const val DEGREES_ACROSS = 200f

/** The car in 3D; a finger turns it. See-through until [onShown], and for good after [onFailed]. */
@Composable
internal fun LiveCarView(
    colour: String,
    shape: CarShape,
    onShown: () -> Unit,
    onFailed: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shown by rememberUpdatedState(onShown)
    val failed by rememberUpdatedState(onFailed)
    // The same holder for the whole life of the view: the finger needs it outside of AndroidView.
    val view = remember { arrayOfNulls<CarTextureView>(1) }
    AndroidView(
        factory = { context -> CarTextureView(context, { shown() }, { failed() }).also { view[0] = it } },
        update = { it.show(shape, CarPaint.of(colour)) },
        onRelease = { view[0] = null },
        modifier = modifier.pointerInput(Unit) {
            detectHorizontalDragGestures(
                onDragStart = { view[0]?.stage?.grab() },
                onDragEnd = { view[0]?.stage?.letGo() },
                onDragCancel = { view[0]?.stage?.letGo() },
            ) { change, across ->
                change.consume()
                view[0]?.stage?.drag(-across / size.width * DEGREES_ACROSS)
            }
        },
    )
}

/** Gives the car's thread a surface to draw on and takes it back when the view leaves the screen. */
private class CarTextureView(context: Context, private val onShown: () -> Unit, private val onFailed: () -> Unit) :
    TextureView(context), TextureView.SurfaceTextureListener {

    var stage: CarStage? = null
        private set
    private var shape = CarShape()
    private var paint = CarPaint.SAND

    init {
        isOpaque = false
        surfaceTextureListener = this
    }

    fun show(shape: CarShape, paint: CarPaint) {
        this.shape = shape
        this.paint = paint
        stage?.show(shape, paint)
    }

    override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
        stage = CarStage(context.applicationContext, onShown, onFailed).also {
            it.show(shape, paint)
            it.open(surface, width, height)
        }
    }

    override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) {
        stage?.resize(width, height)
    }

    /** False: the car's thread may still be drawing and releases the surface when it is done. */
    override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
        stage?.close()
        stage = null
        return false
    }

    override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit
}
