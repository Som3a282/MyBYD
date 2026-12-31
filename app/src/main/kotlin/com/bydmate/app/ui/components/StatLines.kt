package com.bydmate.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bydmate.app.R
import com.bydmate.app.domain.stats.StatsPeriod
import kotlin.math.abs
import com.bydmate.app.ui.theme.BydTheme

/** The one number a statistics panel leads with, and how it moved since the period before. */
@Composable
fun StatHeadline(value: String, unit: String, note: String?, modifier: Modifier = Modifier) {
    val colors = BydTheme.colors
    Column(modifier) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(value, color = colors.textPrimary, fontSize = 36.sp, fontWeight = FontWeight.Light, maxLines = 1, modifier = Modifier.alignByBaseline())
            Text(unit, color = colors.textSecondary, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.alignByBaseline())
        }
        if (note != null) Text(note, color = colors.textSecondary, fontSize = 14.sp)
    }
}

/** "12% less than the same days last month", or null when there is nothing to compare with. */
@Composable
fun changeNote(percent: Int?, period: StatsPeriod?): String? {
    if (percent == null || period == null) return null
    val against = stringResource(
        when (period) {
            StatsPeriod.DAY -> R.string.stats_vs_day
            StatsPeriod.WEEK -> R.string.stats_vs_week
            StatsPeriod.MONTH -> R.string.stats_vs_month
            StatsPeriod.YEAR -> R.string.stats_vs_year
        },
    )
    return when {
        percent == 0 -> stringResource(R.string.stats_same, against)
        percent > 0 -> stringResource(R.string.stats_more, percent, against)
        else -> stringResource(R.string.stats_less, abs(percent), against)
    }
}

@Composable
fun StatLine(label: String, value: String, modifier: Modifier = Modifier) {
    val colors = BydTheme.colors
    Row(
        modifier.fillMaxWidth().heightIn(min = 36.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(label, color = colors.textSecondary, fontSize = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        Text(value, color = colors.textPrimary, fontSize = 16.sp, maxLines = 1)
    }
}

/** A named part of a whole: the bar shows the part, the text says the amount. */
@Composable
fun ShareLine(label: String, value: String, part: Float) {
    val colors = BydTheme.colors
    Column {
        StatLine(label, value)
        Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(colors.barTrack)) {
            Box(Modifier.fillMaxWidth(part.coerceIn(0f, 1f)).fillMaxHeight().background(colors.accent))
        }
    }
}

@Composable
fun PanelHeading(text: String, modifier: Modifier = Modifier) {
    Text(text, color = BydTheme.colors.textPrimary, fontSize = 18.sp, fontWeight = FontWeight.Medium, modifier = modifier)
}

/** Month and day rows of the trip and charge lists: the name, then its totals, then a hairline. */
@Composable
fun GroupRow(title: String, main: Boolean, expanded: Boolean, onClick: () -> Unit, totals: @Composable () -> Unit) {
    val colors = BydTheme.colors
    Column {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button, onClick = onClick)
                .heightIn(min = if (main) 60.dp else 52.dp)
                .padding(start = if (main) 0.dp else 12.dp, end = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                if (expanded) Icons.Outlined.KeyboardArrowDown else Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                contentDescription = null,
                tint = colors.textMuted,
                modifier = Modifier.size(22.dp),
            )
            Text(
                title,
                color = colors.textPrimary,
                fontSize = if (main) 20.sp else 17.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) { totals() }
        }
        HorizontalDivider(color = colors.divider)
    }
}
