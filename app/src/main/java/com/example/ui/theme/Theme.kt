package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val IspRadarLightColorScheme = lightColorScheme(
    primary = PrimaryBlue,
    onPrimary = LightCardBg,
    primaryContainer = PrimaryBlueSoft,
    onPrimaryContainer = PrimaryBlue,
    secondary = SecondaryCyan,
    onSecondary = LightCardBg,
    secondaryContainer = SecondaryCyanSoft,
    onSecondaryContainer = TextPrimary,
    tertiary = StatusSuccess,
    onTertiary = LightCardBg,
    background = LightBgMain,
    onBackground = TextPrimary,
    surface = LightCardBg,
    onSurface = TextPrimary,
    surfaceVariant = LightBgSecondary,
    onSurfaceVariant = TextSecondary,
    surfaceContainerLowest = LightCardBg,
    surfaceContainerLow = LightBgMain,
    surfaceContainer = LightBgSecondary,
    surfaceContainerHigh = BorderSubtle,
    outline = BorderSubtle,
    outlineVariant = DividerSubtle,
    error = StatusError,
    onError = LightCardBg,
    errorContainer = StatusErrorSoft,
    onErrorContainer = StatusError,
)

val IspRadarShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(24.dp),
)

@Composable
fun IspRadarTheme(
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = IspRadarLightColorScheme,
        typography = RadarTypography,
        shapes = IspRadarShapes,
        content = content,
    )
}
