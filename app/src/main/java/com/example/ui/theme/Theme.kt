package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val ColorElevatedHighest = androidx.compose.ui.graphics.Color(0xFF303C46)

private val EcoDriveDarkColorScheme = darkColorScheme(
    primary = EmeraldEco,
    onPrimary = OnEmerald,
    primaryContainer = EmeraldDim,
    onPrimaryContainer = EmeraldOnContainer,
    secondary = CyanTelemetry,
    onSecondary = ObsidianBg,
    secondaryContainer = CyanDim,
    onSecondaryContainer = TextPrimary,
    tertiary = AmberCaution,
    onTertiary = ObsidianBg,
    tertiaryContainer = AmberDim,
    onTertiaryContainer = TextPrimary,
    error = CoralAlert,
    onError = OnCoral,
    errorContainer = CoralDim,
    onErrorContainer = TextPrimary,
    background = ObsidianBg,
    onBackground = TextPrimary,
    surface = GraphiteSurface,
    onSurface = TextPrimary,
    surfaceVariant = SlateSurface,
    onSurfaceVariant = TextSecondary,
    surfaceContainerLowest = ObsidianBg,
    surfaceContainerLow = GraphiteSurface,
    surfaceContainer = SlateSurface,
    surfaceContainerHigh = ElevatedSlate,
    surfaceContainerHighest = ColorElevatedHighest,
    outline = BorderSubtle,
    outlineVariant = SlateSurface
)

private val EcoDriveShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

@Composable
fun EcoDriveTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = EcoDriveDarkColorScheme,
        typography = EcoDriveTypography,
        shapes = EcoDriveShapes,
        content = content
    )
}
