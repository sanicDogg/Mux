package com.example.mux.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext

internal val LocalMuxSemanticColors = staticCompositionLocalOf { MuxLightSemanticColors }
internal val LocalMuxSpacing = staticCompositionLocalOf { DefaultMuxSpacing }

@Composable
fun MuxTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    // Dynamic color is available on Android 12+
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit
) {
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }

        darkTheme -> MuxDarkColorScheme
        else -> MuxLightColorScheme
    }

    val semanticColors = if (darkTheme) MuxDarkSemanticColors else MuxLightSemanticColors

    CompositionLocalProvider(
        LocalMuxSemanticColors provides semanticColors,
        LocalMuxSpacing provides DefaultMuxSpacing,
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            shapes = MuxShapes,
            content = content
        )
    }
}

/** Semantic status/terminal colors and spacing tokens for the control hub. */
val MaterialTheme.muxColors: MuxSemanticColors
    @Composable
    @ReadOnlyComposable
    get() = LocalMuxSemanticColors.current

val MaterialTheme.spacing: MuxSpacing
    @Composable
    @ReadOnlyComposable
    get() = LocalMuxSpacing.current