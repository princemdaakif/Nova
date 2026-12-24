package com.nova.aakif.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.unit.dp
import com.nova.aakif.data.local.ThemeMode

val LocalHighContrast = compositionLocalOf { false }
val LocalLargeTouchControls = compositionLocalOf { false }

private val LightColors = lightColorScheme(
    primary = NovaPrimaryLight,
    onPrimary = NovaOnPrimaryLight,
    primaryContainer = NovaPrimaryContainerLight,
    onPrimaryContainer = NovaOnPrimaryContainerLight,
    secondary = NovaSecondaryLight,
    onSecondary = NovaOnSecondaryLight,
    secondaryContainer = NovaSecondaryContainerLight,
    onSecondaryContainer = NovaOnSecondaryContainerLight,
    tertiary = NovaTertiaryLight,
    onTertiary = NovaOnTertiaryLight,
    tertiaryContainer = NovaTertiaryContainerLight,
    onTertiaryContainer = NovaOnTertiaryContainerLight,
    background = NovaBackgroundLight,
    onBackground = NovaOnBackgroundLight,
    surface = NovaSurfaceLight,
    onSurface = NovaOnSurfaceLight,
    surfaceVariant = NovaSurfaceVariantLight,
    onSurfaceVariant = NovaOnSurfaceVariantLight,
    outline = NovaOutlineLight,
    error = NovaErrorLight
)

private val DarkColors = darkColorScheme(
    primary = NovaPrimaryDark,
    onPrimary = NovaOnPrimaryDark,
    primaryContainer = NovaPrimaryContainerDark,
    onPrimaryContainer = NovaOnPrimaryContainerDark,
    secondary = NovaSecondaryDark,
    onSecondary = NovaOnSecondaryDark,
    secondaryContainer = NovaSecondaryContainerDark,
    onSecondaryContainer = NovaOnSecondaryContainerDark,
    tertiary = NovaTertiaryDark,
    onTertiary = NovaOnTertiaryDark,
    tertiaryContainer = NovaTertiaryContainerDark,
    onTertiaryContainer = NovaOnTertiaryContainerDark,
    background = NovaBackgroundDark,
    onBackground = NovaOnBackgroundDark,
    surface = NovaSurfaceDark,
    onSurface = NovaOnSurfaceDark,
    surfaceVariant = NovaSurfaceVariantDark,
    onSurfaceVariant = NovaOnSurfaceVariantDark,
    outline = NovaOutlineDark,
    error = NovaErrorDark
)

private val HighContrastDarkColors = darkColorScheme(
    primary = NovaPrimaryHCDark,
    onPrimary = NovaOnPrimaryHCDark,
    primaryContainer = NovaPrimaryContainerHCDark,
    onPrimaryContainer = NovaOnPrimaryContainerHCDark,
    secondary = NovaSecondaryHCDark,
    onSecondary = NovaOnSecondaryHCDark,
    secondaryContainer = NovaSecondaryContainerHCDark,
    onSecondaryContainer = NovaOnSecondaryContainerHCDark,
    tertiary = NovaTertiaryHCDark,
    onTertiary = NovaOnTertiaryHCDark,
    tertiaryContainer = NovaTertiaryContainerHCDark,
    onTertiaryContainer = NovaOnTertiaryContainerHCDark,
    background = NovaBackgroundHCDark,
    onBackground = NovaOnBackgroundHCDark,
    surface = NovaSurfaceHCDark,
    onSurface = NovaOnSurfaceHCDark,
    surfaceVariant = NovaSurfaceVariantHCDark,
    onSurfaceVariant = NovaOnSurfaceVariantHCDark,
    outline = NovaOutlineHCDark,
    outlineVariant = NovaOutlineHCDark,
    error = NovaErrorHCDark
)

private val HighContrastLightColors = lightColorScheme(
    primary = NovaPrimaryHCLight,
    onPrimary = NovaOnPrimaryHCLight,
    primaryContainer = NovaPrimaryContainerHCLight,
    onPrimaryContainer = NovaOnPrimaryContainerHCLight,
    secondary = NovaSecondaryHCLight,
    onSecondary = NovaOnSecondaryHCLight,
    secondaryContainer = NovaSecondaryContainerHCLight,
    onSecondaryContainer = NovaOnSecondaryContainerHCLight,
    tertiary = NovaTertiaryHCLight,
    onTertiary = NovaOnTertiaryHCLight,
    tertiaryContainer = NovaTertiaryContainerHCLight,
    onTertiaryContainer = NovaOnTertiaryContainerHCLight,
    background = NovaBackgroundHCLight,
    onBackground = NovaOnBackgroundHCLight,
    surface = NovaSurfaceHCLight,
    onSurface = NovaOnSurfaceHCLight,
    surfaceVariant = NovaSurfaceVariantHCLight,
    onSurfaceVariant = NovaOnSurfaceVariantHCLight,
    outline = NovaOutlineHCLight,
    outlineVariant = NovaOutlineHCLight,
    error = NovaErrorHCLight
)

val NovaShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun NovaTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    largeTouchControls: Boolean = false,
    content: @Composable () -> Unit
) {
    val isHighContrast = themeMode == ThemeMode.HIGH_CONTRAST_DARK || themeMode == ThemeMode.HIGH_CONTRAST_LIGHT
    val colorScheme = when (themeMode) {
        ThemeMode.SYSTEM -> if (isSystemInDarkTheme()) DarkColors else LightColors
        ThemeMode.LIGHT -> LightColors
        ThemeMode.DARK -> DarkColors
        ThemeMode.HIGH_CONTRAST_DARK -> HighContrastDarkColors
        ThemeMode.HIGH_CONTRAST_LIGHT -> HighContrastLightColors
    }
    CompositionLocalProvider(
        LocalHighContrast provides isHighContrast,
        LocalLargeTouchControls provides largeTouchControls
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = NovaTypography,
            shapes = NovaShapes,
            content = content
        )
    }
}

