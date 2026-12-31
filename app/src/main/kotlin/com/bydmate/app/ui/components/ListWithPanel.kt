package com.bydmate.app.ui.components

import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

private val SideBySideMinWidth = 760.dp

/** A list with its statistics beside it, or below it when split screen leaves no room for both. */
@Composable
fun ListWithPanel(list: @Composable (Modifier) -> Unit, panel: @Composable (Modifier) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        if (maxWidth >= SideBySideMinWidth) {
            Row(Modifier.fillMaxSize()) {
                list(Modifier.weight(0.65f).fillMaxHeight())
                Spacer(Modifier.width(32.dp))
                panel(Modifier.weight(0.35f).fillMaxHeight())
            }
        } else {
            Column(Modifier.fillMaxSize()) {
                list(Modifier.weight(0.55f).fillMaxWidth())
                Spacer(Modifier.height(16.dp))
                panel(Modifier.weight(0.45f).fillMaxWidth())
            }
        }
    }
}

/** The filters above a list; they take a second line when split screen has no room for one. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FilterTrays(modifier: Modifier = Modifier, trays: @Composable () -> Unit) {
    FlowRow(
        modifier,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) { trays() }
}
