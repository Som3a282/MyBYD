package com.bydmate.app.ui.components

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.DrawScope
import com.bydmate.app.ui.theme.BotColors
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

private const val STEP_MS = 40L
private const val TURN_MS = 1100f
private const val BLINK_EVERY_MS = 4200L
private const val BLINK_MS = 140L
private const val MOUTH_BARS = 5

/** [turn] runs 0..1 over and over while something is happening; [blink] closes the eyes. */
private data class BotFrame(val turn: Float = 0f, val blink: Boolean = false)

/** The assistant's face, drawn so it stays sharp at any size. */
@Composable
fun BotFace(mood: BotMood, modifier: Modifier = Modifier) {
    // Stepped, not once per screen frame: speech recognition needs the processor at the same time.
    var frame by remember { mutableStateOf(BotFrame()) }
    LaunchedEffect(mood) {
        frame = BotFrame()
        while (mood == BotMood.READY) {
            delay(BLINK_EVERY_MS)
            frame = BotFrame(blink = true)
            delay(BLINK_MS)
            frame = BotFrame()
        }
        while (mood != BotMood.OFF) {
            delay(STEP_MS)
            frame = BotFrame(turn = (frame.turn + STEP_MS / TURN_MS) % 1f)
        }
    }
    Canvas(modifier) {
        drawHead(mood, frame)
        drawEyes(mood, frame)
        drawMouth(mood, frame)
    }
}

/** Everything below is laid out on a 100 x 100 grid. */
private val DrawScope.unit: Float get() = size.minDimension / 100f

private fun DrawScope.at(x: Float, y: Float) =
    Offset(center.x + (x - 50f) * unit, center.y + (y - 50f) * unit)

private fun box(x: Float, y: Float, w: Float, h: Float) = Rect(Offset(x, y), Size(w, h))

private fun DrawScope.block(brush: Brush, box: Rect, corner: Float) =
    drawRoundRect(brush, at(box.left, box.top), box.size * unit, CornerRadius(corner * unit))

private fun DrawScope.block(color: Color, box: Rect, corner: Float) = block(SolidColor(color), box, corner)

private fun wave(turn: Float, shift: Float = 0f): Float = sin((turn + shift) * 2 * PI).toFloat()

private fun lightOf(mood: BotMood): Color = if (mood == BotMood.OFF) BotColors.eyesOff else BotColors.eyes

private fun DrawScope.drawHead(mood: BotMood, frame: BotFrame) {
    block(BotColors.joint, box(48f, 10f, 4f, 14f), 2f)
    val glow = if (mood == BotMood.LISTENING) 1f + 0.35f * abs(wave(frame.turn)) else 1f
    drawCircle(lightOf(mood), radius = 5f * unit * glow, center = at(50f, 9f))
    block(BotColors.joint, box(3f, 44f, 10f, 24f), 5f)
    block(BotColors.joint, box(87f, 44f, 10f, 24f), 5f)
    val shell = Brush.verticalGradient(
        listOf(BotColors.shellTop, BotColors.shellBottom), startY = at(0f, 20f).y, endY = at(0f, 94f).y,
    )
    block(shell, box(8f, 20f, 84f, 74f), 27f)
    block(BotColors.visorEdge, box(16f, 31f, 68f, 50f), 20f)
    block(BotColors.visor, box(17.5f, 32.5f, 65f, 47f), 18.5f)
}

private fun DrawScope.drawEyes(mood: BotMood, frame: BotFrame) {
    val height = when {
        mood == BotMood.OFF || frame.blink -> 3f
        mood == BotMood.LISTENING -> 19f
        mood == BotMood.THINKING -> 11f
        else -> 16f
    }
    // Thinking looks from side to side, and up.
    val thinking = mood == BotMood.THINKING
    val dx = if (thinking) 5f * wave(frame.turn) else 0f
    val middle = if (thinking) 47f else 51f
    for (x in listOf(36f, 64f)) {
        block(lightOf(mood), box(x - 5f + dx, middle - height / 2, 10f, height), 5f)
    }
}

private fun DrawScope.drawMouth(mood: BotMood, frame: BotFrame) {
    if (mood == BotMood.OFF || mood == BotMood.THINKING) return
    if (mood == BotMood.READY) {
        block(BotColors.eyes, box(44f, 67f, 12f, 3f), 1.5f)
        return
    }
    val reach = if (mood == BotMood.SPEAKING) 9f else 4f
    for (i in 0 until MOUTH_BARS) {
        val height = 3f + reach * abs(wave(frame.turn, i * 0.17f))
        block(BotColors.eyes, box(39.5f + i * 4.5f, 69f - height / 2, 3f, height), 1.5f)
    }
}
