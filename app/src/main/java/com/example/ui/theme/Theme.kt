package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val AutoMindDarkColorScheme = darkColorScheme(
    primary = CyanMintPrimary,
    onPrimary = CyanMintOnPrimary,
    primaryContainer = CyanMintContainer,
    onPrimaryContainer = CyanMintOnContainer,
    secondary = AmberSecondary,
    onSecondary = AmberOnSecondary,
    secondaryContainer = AmberContainer,
    onSecondaryContainer = AmberOnContainer,
    tertiary = IndigoTertiary,
    onTertiary = IndigoOnTertiary,
    tertiaryContainer = IndigoContainer,
    onTertiaryContainer = IndigoOnContainer,
    background = VoidBackground,
    onBackground = MistText,
    surface = ObsidianSurfaceLow,
    onSurface = MistText,
    surfaceVariant = ObsidianSurfaceHigh,
    onSurfaceVariant = SlateMutedText,
    surfaceContainerLowest = ObsidianSurfaceLowest,
    surfaceContainerLow = ObsidianSurfaceLow,
    surfaceContainer = ObsidianSurface,
    surfaceContainerHigh = ObsidianSurfaceHigh,
    surfaceContainerHighest = ObsidianSurfaceHighest,
    outline = HairlineOutline,
    outlineVariant = HairlineOutlineVariant,
    error = SignalError,
    onError = SignalOnError,
    errorContainer = SignalErrorContainer,
    onErrorContainer = SignalOnErrorContainer
)

private val AutoMindLightColorScheme = lightColorScheme(
    primary = LightPrimary,
    onPrimary = Color.White,
    primaryContainer = LightPrimaryContainer,
    onPrimaryContainer = LightOnPrimaryContainer,
    secondary = LightSecondary,
    onSecondary = Color.White,
    secondaryContainer = LightSecondaryContainer,
    onSecondaryContainer = LightOnSecondaryContainer,
    tertiary = Color(0xFF3A52B4),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFDCE2FF),
    onTertiaryContainer = Color(0xFF0E1B4A),
    background = LightBackground,
    onBackground = LightText,
    surface = LightSurface,
    onSurface = LightText,
    surfaceVariant = LightSurfaceHigh,
    onSurfaceVariant = LightMutedText,
    surfaceContainerLowest = LightSurface,
    surfaceContainerLow = LightSurfaceLow,
    surfaceContainer = LightSurface,
    surfaceContainerHigh = LightSurfaceHigh,
    surfaceContainerHighest = Color(0xFFD6DFEA),
    outline = LightOutline,
    outlineVariant = Color(0xFFDCE4EE),
    error = Color(0xFFC62828),
    onError = Color.White
)

val AutoMindShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun AutoMindTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) AutoMindDarkColorScheme else AutoMindLightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = AutoMindTypography,
        shapes = AutoMindShapes,
        content = content
    )
}
