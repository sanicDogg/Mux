package com.example.mux.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Immutable spacing tokens for the control hub. Access via MaterialTheme.spacing
 * instead of hardcoding dimensions in screens/components.
 *
 * Flat primitive (Dp) holder only — safe to mark [Immutable].
 */
@Immutable
data class MuxSpacing(
    /** Outer screen margin around scrollable content. */
    val screenMargin: Dp = 16.dp,
    /** Vertical gap between major sections/cards on a screen. */
    val sectionGap: Dp = 16.dp,
    /** Inner padding of cards and section containers. */
    val contentPadding: Dp = 16.dp,
    /** Gap between sibling items inside a section/list. */
    val itemGap: Dp = 12.dp,
    /** Gap between an icon and its adjacent label. */
    val iconGap: Dp = 8.dp,
    /** Tight padding for chips, terminal rows and compact controls. */
    val compactPadding: Dp = 8.dp,
    /** Minimal gap for dense rows (e.g. log lines, badge-to-text). */
    val microGap: Dp = 4.dp,
)

internal val DefaultMuxSpacing = MuxSpacing()