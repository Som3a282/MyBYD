package com.bydmate.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bydmate.app.ui.theme.BydTheme

private val HairlineWidth = 1.dp
internal val CapsuleTouchTargetMin = 48.dp
private val CapsulePillMinHeight = 40.dp
private val CapsuleTrayPad = 4.dp

/**
 * Plain tonal surface: a card is a flat fill, and a row ([subtle]) is the page itself with a hairline
 * under it, the way the car's own lists look.
 */
fun Modifier.bydGlassSurface(
    cornerRadius: Dp = 12.dp,
    subtle: Boolean = false,
    borderOverride: Color? = null,
): Modifier = composed {
    val colors = BydTheme.colors
    val shape = RoundedCornerShape(cornerRadius)
    when {
        borderOverride != null -> clip(shape).background(colors.cardSurface, shape).border(1.dp, borderOverride, shape)
        subtle -> drawBehind {
            val y = size.height - HairlineWidth.toPx() / 2f
            drawLine(colors.divider, Offset(0f, y), Offset(size.width, y), HairlineWidth.toPx())
        }
        else -> clip(shape).background(colors.cardSurface, shape)
    }
}

/** Flat inset surface for bars, strips and charts; [deep] is the darker track under a progress fill. */
fun Modifier.bydRecessedWell(
    cornerRadius: Dp = 10.dp,
    deep: Boolean = false,
): Modifier = composed {
    val polish = BydTheme.polish
    val shape = RoundedCornerShape(cornerRadius)
    clip(shape).background(if (deep) polish.wellTrack else polish.wellBackground, shape)
}

/** Tray holding segmented filter or metric tabs, 48 dp high so every tab is easy to hit. */
@Composable
fun BydCapsuleTray(
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit,
) {
    Row(
        modifier = modifier
            .heightIn(min = CapsuleTouchTargetMin)
            .clip(CircleShape)
            .background(BydTheme.polish.pillTray, CircleShape)
            .padding(horizontal = CapsuleTrayPad),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

/** One tab inside [BydCapsuleTray]; the selected one gets the grey fill the car uses for selection. */
@Composable
fun BydCapsuleTab(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    fontSize: TextUnit = 15.sp,
) {
    val colors = BydTheme.colors
    val active = selected && enabled
    val textColor = when {
        !enabled -> colors.textMuted.copy(alpha = 0.4f)
        selected -> colors.onSelected
        else -> colors.textSecondary
    }
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .heightIn(min = CapsuleTouchTargetMin)
            .widthIn(min = CapsuleTouchTargetMin)
            .clip(CircleShape)
            .semantics { this.selected = selected }
            .clickable(enabled = enabled, role = Role.Tab, onClick = onClick),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .clip(CircleShape)
                .background(if (active) colors.selectedFill else Color.Transparent, CircleShape)
                .heightIn(min = CapsulePillMinHeight)
                .widthIn(min = CapsuleTouchTargetMin)
                .padding(horizontal = 8.dp, vertical = 4.dp),
        ) {
            Text(
                text = label,
                color = textColor,
                fontSize = fontSize,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
