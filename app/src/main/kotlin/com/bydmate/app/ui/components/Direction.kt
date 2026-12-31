package com.bydmate.app.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection

private const val LTR_ISOLATE = '\u2066'
private const val END_ISOLATE = '\u2069'

/** Keeps "70→59" and "/100" in that order inside Arabic text, where they would read backwards. */
fun leftToRight(text: String): String = "$LTR_ISOLATE$text$END_ISOLATE"

/** Arrow between two values laid out as separate texts: it follows the reading direction. */
@Composable
fun forwardArrow(): String = if (LocalLayoutDirection.current == LayoutDirection.Rtl) "←" else "→"
