package com.bydmate.app.ui.dashboard

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bydmate.app.R
import com.bydmate.app.data.car.CarPictureStatus
import com.bydmate.app.data.car.CarShape
import com.bydmate.app.data.car.ResolvedDashboardBg
import com.bydmate.app.ui.components.BydSecondaryButton
import com.bydmate.app.ui.theme.BydTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Height of the ground shadow against the picture, and how far it sits above its lower edge. */
private const val PICTURE_ASPECT_SHADOW = 0.07f

@Composable
internal fun CarPictureView(
    bg: ResolvedDashboardBg,
    status: CarPictureStatus,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    shape: CarShape = CarShape(),
) {
    Box(modifier, contentAlignment = Alignment.BottomCenter) {
        val model = (bg as? ResolvedDashboardBg.Car)?.picture?.model
        if (model != null) CarView(model, shape, Modifier.fillMaxSize())
        val painter = when (bg) {
            ResolvedDashboardBg.None -> null
            // The stand-in is another model: it must not pass for a car whose own picture is on its way.
            is ResolvedDashboardBg.Preset -> if (status == CarPictureStatus.IDLE) painterResource(bg.preset.drawableRes) else null
            is ResolvedDashboardBg.CustomPhoto -> filePainter(bg.path, bg.revision)
            is ResolvedDashboardBg.Car -> bg.path?.let { filePainter(it, 0L) }
        }
        val grounded = bg is ResolvedDashboardBg.Car
        // A car is never mirrored: its badge and plate must read the right way in Arabic too.
        if (painter != null) CarImage(painter, grounded, if (bg is ResolvedDashboardBg.Preset) 0.45f else 1f)
        if (status != CarPictureStatus.IDLE) PictureNotice(status, onRetry)
    }
}

@Composable
private fun CarImage(painter: Painter, grounded: Boolean, opacity: Float) {
    val shadow = BydTheme.polish.carGroundShadow
    Image(
        painter = painter,
        contentDescription = null,
        contentScale = ContentScale.Fit,
        alignment = Alignment.BottomCenter,
        modifier = Modifier
            .fillMaxSize()
            .alpha(opacity)
            .drawBehind {
                if (!grounded) return@drawBehind
                val ratio = painter.intrinsicSize.width / painter.intrinsicSize.height
                val radius = minOf(size.width, size.height * ratio) / 2f
                val center = Offset(size.width / 2f, size.height * (1f - PICTURE_ASPECT_SHADOW))
                scale(1f, PICTURE_ASPECT_SHADOW * 2f, center) {
                    drawCircle(Brush.radialGradient(listOf(shadow, shadow, Color.Transparent), center, radius), radius, center)
                }
            },
    )
}

@Composable
private fun filePainter(path: String, revision: Long): Painter? {
    var bitmap by remember(path, revision) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(path, revision) { bitmap = withContext(Dispatchers.IO) { decodeCustomBackground(path) } }
    return bitmap?.let { remember(it) { BitmapPainter(it) } }
}

@Composable
private fun PictureNotice(status: CarPictureStatus, onRetry: () -> Unit) {
    val failed = status == CarPictureStatus.FAILED
    Row(
        Modifier.clip(CircleShape).background(BydTheme.colors.cardSurface).padding(start = 20.dp, end = if (failed) 4.dp else 20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            stringResource(if (failed) R.string.car_picture_failed else R.string.car_picture_downloading),
            color = BydTheme.colors.textSecondary,
            fontSize = 15.sp,
            modifier = Modifier.weight(1f, fill = false).padding(vertical = 12.dp),
        )
        if (failed) BydSecondaryButton(stringResource(R.string.car_picture_retry), onRetry, Modifier.padding(start = 12.dp))
    }
}
