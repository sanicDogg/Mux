package com.example.mux.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

/**
 * Shared Material 3 shape scale for the control hub:
 * - extraSmall (4dp): badges, chips, small status pills.
 * - small (8dp): text fields, terminal surface, compact controls.
 * - medium (12dp): cards and standard surfaces.
 * - large (16dp): prominent containers, sheets.
 * - extraLarge (24dp): dialogs, hero surfaces.
 */
val MuxShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(24.dp),
)