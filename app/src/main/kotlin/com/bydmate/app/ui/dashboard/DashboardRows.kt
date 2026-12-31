package com.bydmate.app.ui.dashboard

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bydmate.app.ui.theme.BydTheme

@Composable
internal fun SectionGap() {
    HorizontalDivider(Modifier.padding(vertical = 10.dp), color = BydTheme.colors.divider)
}

@Composable
internal fun PanelTitle(text: String) {
    Text(text, color = BydTheme.colors.textPrimary, fontSize = 18.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(bottom = 4.dp))
}

@Composable
internal fun Facts(content: @Composable RowScope.() -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), content = content)
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun Fact(value: String, label: String, modifier: Modifier, color: Color? = null, onClick: (() -> Unit)? = null) {
    val colors = BydTheme.colors
    Column(
        modifier
            .then(if (onClick != null) Modifier.combinedClickable(role = Role.Button, onClick = onClick) else Modifier)
            .heightIn(min = 48.dp),
    ) {
        Text(value, color = color ?: colors.textPrimary, fontSize = 24.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(label, color = colors.textSecondary, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/** Name on one side, value on the other, the way the car's own lists are built. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun PanelRow(
    label: String,
    value: String,
    note: String? = null,
    labelColor: Color? = null,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    val colors = BydTheme.colors
    Row(
        Modifier.fillMaxWidth().combinedClickable(role = Role.Button, onLongClick = onLongClick, onClick = onClick).heightIn(min = 52.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, color = labelColor ?: colors.textPrimary, fontSize = 17.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (note != null) Text(note, color = colors.textSecondary, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Text(value, color = colors.textPrimary, fontSize = 17.sp, maxLines = 1)
        Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, tint = colors.textMuted, modifier = Modifier.size(20.dp))
    }
}
