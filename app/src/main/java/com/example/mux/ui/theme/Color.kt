package com.example.mux.ui.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

// ---------------------------------------------------------------------------
// Mux control-hub brand palette — restrained deep teal primary, slate-blue
// secondary and a muted amber tertiary over cool neutral surfaces.
// ---------------------------------------------------------------------------

// Light scheme seeds
private val TealPrimaryLight = Color(0xFF00696E)
private val OnPrimaryLight = Color(0xFFFFFFFF)
private val PrimaryContainerLight = Color(0xFF9CF1F6)
private val OnPrimaryContainerLight = Color(0xFF002022)

private val SlateSecondaryLight = Color(0xFF4A6367)
private val OnSecondaryLight = Color(0xFFFFFFFF)
private val SecondaryContainerLight = Color(0xFFCCE8EC)
private val OnSecondaryContainerLight = Color(0xFF051F23)

private val AmberTertiaryLight = Color(0xFF6E5D0E)
private val OnTertiaryLight = Color(0xFFFFFFFF)
private val TertiaryContainerLight = Color(0xFFF9E287)
private val OnTertiaryContainerLight = Color(0xFF221B00)

private val ErrorLight = Color(0xFFBA1A1A)
private val OnErrorLight = Color(0xFFFFFFFF)
private val ErrorContainerLight = Color(0xFFFFDAD6)
private val OnErrorContainerLight = Color(0xFF410002)

private val BackgroundLight = Color(0xFFF7FAFA)
private val OnBackgroundLight = Color(0xFF191C1D)
private val SurfaceLight = Color(0xFFF7FAFA)
private val OnSurfaceLight = Color(0xFF191C1D)
private val SurfaceVariantLight = Color(0xFFDAE4E5)
private val OnSurfaceVariantLight = Color(0xFF3F484A)
private val SurfaceDimLight = Color(0xFFD7DBDB)
private val SurfaceBrightLight = Color(0xFFF7FAFA)
private val SurfaceContainerLowestLight = Color(0xFFFFFFFF)
private val SurfaceContainerLowLight = Color(0xFFF1F4F4)
private val SurfaceContainerLight = Color(0xFFEBEFEF)
private val SurfaceContainerHighLight = Color(0xFFE5E9E9)
private val SurfaceContainerHighestLight = Color(0xFFDFE3E3)
private val InverseSurfaceLight = Color(0xFF2E3132)
private val InverseOnSurfaceLight = Color(0xFFEFF1F1)
private val InversePrimaryLight = Color(0xFF80D4DA)
private val OutlineLight = Color(0xFF6F797A)
private val OutlineVariantLight = Color(0xFFBEC8CA)
private val ScrimLight = Color(0xFF000000)

// Dark scheme seeds
private val TealPrimaryDark = Color(0xFF80D4DA)
private val OnPrimaryDark = Color(0xFF003739)
private val PrimaryContainerDark = Color(0xFF004F53)
private val OnPrimaryContainerDark = Color(0xFF9CF1F6)

private val SlateSecondaryDark = Color(0xFFB1CBD0)
private val OnSecondaryDark = Color(0xFF1C3438)
private val SecondaryContainerDark = Color(0xFF334B4F)
private val OnSecondaryContainerDark = Color(0xFFCCE8EC)

private val AmberTertiaryDark = Color(0xFFDCC66E)
private val OnTertiaryDark = Color(0xFF3A3000)
private val TertiaryContainerDark = Color(0xFF544600)
private val OnTertiaryContainerDark = Color(0xFFF9E287)

private val ErrorDark = Color(0xFFFFB4AB)
private val OnErrorDark = Color(0xFF690005)
private val ErrorContainerDark = Color(0xFF93000A)
private val OnErrorContainerDark = Color(0xFFFFDAD6)

private val BackgroundDark = Color(0xFF101415)
private val OnBackgroundDark = Color(0xFFDFE3E3)
private val SurfaceDark = Color(0xFF101415)
private val OnSurfaceDark = Color(0xFFDFE3E3)
private val SurfaceVariantDark = Color(0xFF3F484A)
private val OnSurfaceVariantDark = Color(0xFFBEC8CA)
private val SurfaceDimDark = Color(0xFF101415)
private val SurfaceBrightDark = Color(0xFF363A3A)
private val SurfaceContainerLowestDark = Color(0xFF0B0F0F)
private val SurfaceContainerLowDark = Color(0xFF191C1D)
private val SurfaceContainerDark = Color(0xFF1D2021)
private val SurfaceContainerHighDark = Color(0xFF272B2B)
private val SurfaceContainerHighestDark = Color(0xFF323536)
private val InverseSurfaceDark = Color(0xFFDFE3E3)
private val InverseOnSurfaceDark = Color(0xFF2E3132)
private val InversePrimaryDark = Color(0xFF00696E)
private val OutlineDark = Color(0xFF899394)
private val OutlineVariantDark = Color(0xFF3F484A)
private val ScrimDark = Color(0xFF000000)

/** Full Material 3 role mapping for the branded light scheme. */
internal val MuxLightColorScheme = lightColorScheme(
    primary = TealPrimaryLight,
    onPrimary = OnPrimaryLight,
    primaryContainer = PrimaryContainerLight,
    onPrimaryContainer = OnPrimaryContainerLight,
    inversePrimary = InversePrimaryLight,
    secondary = SlateSecondaryLight,
    onSecondary = OnSecondaryLight,
    secondaryContainer = SecondaryContainerLight,
    onSecondaryContainer = OnSecondaryContainerLight,
    tertiary = AmberTertiaryLight,
    onTertiary = OnTertiaryLight,
    tertiaryContainer = TertiaryContainerLight,
    onTertiaryContainer = OnTertiaryContainerLight,
    background = BackgroundLight,
    onBackground = OnBackgroundLight,
    surface = SurfaceLight,
    onSurface = OnSurfaceLight,
    surfaceVariant = SurfaceVariantLight,
    onSurfaceVariant = OnSurfaceVariantLight,
    surfaceTint = TealPrimaryLight,
    inverseSurface = InverseSurfaceLight,
    inverseOnSurface = InverseOnSurfaceLight,
    error = ErrorLight,
    onError = OnErrorLight,
    errorContainer = ErrorContainerLight,
    onErrorContainer = OnErrorContainerLight,
    outline = OutlineLight,
    outlineVariant = OutlineVariantLight,
    scrim = ScrimLight,
    surfaceBright = SurfaceBrightLight,
    surfaceDim = SurfaceDimLight,
    surfaceContainer = SurfaceContainerLight,
    surfaceContainerHigh = SurfaceContainerHighLight,
    surfaceContainerHighest = SurfaceContainerHighestLight,
    surfaceContainerLow = SurfaceContainerLowLight,
    surfaceContainerLowest = SurfaceContainerLowestLight,
)

/** Full Material 3 role mapping for the branded dark scheme. */
internal val MuxDarkColorScheme = darkColorScheme(
    primary = TealPrimaryDark,
    onPrimary = OnPrimaryDark,
    primaryContainer = PrimaryContainerDark,
    onPrimaryContainer = OnPrimaryContainerDark,
    inversePrimary = InversePrimaryDark,
    secondary = SlateSecondaryDark,
    onSecondary = OnSecondaryDark,
    secondaryContainer = SecondaryContainerDark,
    onSecondaryContainer = OnSecondaryContainerDark,
    tertiary = AmberTertiaryDark,
    onTertiary = OnTertiaryDark,
    tertiaryContainer = TertiaryContainerDark,
    onTertiaryContainer = OnTertiaryContainerDark,
    background = BackgroundDark,
    onBackground = OnBackgroundDark,
    surface = SurfaceDark,
    onSurface = OnSurfaceDark,
    surfaceVariant = SurfaceVariantDark,
    onSurfaceVariant = OnSurfaceVariantDark,
    surfaceTint = TealPrimaryDark,
    inverseSurface = InverseSurfaceDark,
    inverseOnSurface = InverseOnSurfaceDark,
    error = ErrorDark,
    onError = OnErrorDark,
    errorContainer = ErrorContainerDark,
    onErrorContainer = OnErrorContainerDark,
    outline = OutlineDark,
    outlineVariant = OutlineVariantDark,
    scrim = ScrimDark,
    surfaceBright = SurfaceBrightDark,
    surfaceDim = SurfaceDimDark,
    surfaceContainer = SurfaceContainerDark,
    surfaceContainerHigh = SurfaceContainerHighDark,
    surfaceContainerHighest = SurfaceContainerHighestDark,
    surfaceContainerLow = SurfaceContainerLowDark,
    surfaceContainerLowest = SurfaceContainerLowestDark,
)

// ---------------------------------------------------------------------------
// Semantic colors beyond the Material 3 roles: status accents and the live
// terminal console palette. Access via MaterialTheme.muxColors.
// ---------------------------------------------------------------------------

/**
 * Flat, immutable semantic color tokens (small primitive holder — safe to mark
 * [Immutable]). Terminal colors are intentionally identical in light and dark
 * mode because the console surface is always dark.
 */
@Immutable
data class MuxSemanticColors(
    /** Running / healthy process accent. */
    val success: Color,
    /** Container behind success badges/chips. */
    val onSuccess: Color,
    val successContainer: Color,
    val onSuccessContainer: Color,
    /** Degraded / attention state accent. */
    val warning: Color,
    val onWarning: Color,
    val warningContainer: Color,
    val onWarningContainer: Color,
    /** Stopped / idle process accent (neutral, not an error). */
    val stopped: Color,
    // Terminal console palette (always rendered on a dark surface).
    val terminalBackground: Color,
    val terminalText: Color,
    val terminalMuted: Color,
    val terminalSystem: Color,
    val terminalError: Color,
    val terminalRclone: Color,
    val terminalTuna: Color,
)

internal val MuxLightSemanticColors = MuxSemanticColors(
    success = Color(0xFF2E7D32),
    onSuccess = Color(0xFFFFFFFF),
    successContainer = Color(0xFFCDEACD),
    onSuccessContainer = Color(0xFF0A290D),
    warning = Color(0xFF8A5A00),
    onWarning = Color(0xFFFFFFFF),
    warningContainer = Color(0xFFFFE9C4),
    onWarningContainer = Color(0xFF2B1B00),
    stopped = Color(0xFF6F797A),
    terminalBackground = Color(0xFF14181A),
    terminalText = Color(0xFFDDE3E4),
    terminalMuted = Color(0xFF8A9496),
    terminalSystem = Color(0xFFFFD54F),
    terminalError = Color(0xFFFF8A65),
    terminalRclone = Color(0xFF81C784),
    terminalTuna = Color(0xFF4FC3F7),
)

internal val MuxDarkSemanticColors = MuxSemanticColors(
    success = Color(0xFF8CD690),
    onSuccess = Color(0xFF00390C),
    successContainer = Color(0xFF1B5121),
    onSuccessContainer = Color(0xFFCDEACD),
    warning = Color(0xFFE8C06A),
    onWarning = Color(0xFF422C00),
    warningContainer = Color(0xFF5E4200),
    onWarningContainer = Color(0xFFFFE9C4),
    stopped = Color(0xFF899394),
    terminalBackground = Color(0xFF14181A),
    terminalText = Color(0xFFDDE3E4),
    terminalMuted = Color(0xFF8A9496),
    terminalSystem = Color(0xFFFFD54F),
    terminalError = Color(0xFFFF8A65),
    terminalRclone = Color(0xFF81C784),
    terminalTuna = Color(0xFF4FC3F7),
)