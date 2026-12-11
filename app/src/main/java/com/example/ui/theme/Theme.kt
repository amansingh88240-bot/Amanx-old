package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

@Immutable
data class AmanxTerminalColors(
    val voidBg: Color,
    val panelSurface: Color,
    val elevatedSurface: Color,
    val cardSurface: Color,
    val borderSubtle: Color,
    val bullGreen: Color,
    val bullGreenBg: Color,
    val bearRed: Color,
    val bearRedBg: Color,
    val markCyan: Color,
    val markCyanBg: Color,
    val warningAmber: Color,
    val warningAmberBg: Color,
    val indicatorViolet: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color
)

private val DarkTerminalColors = AmanxTerminalColors(
    voidBg = ObsidianVoid,
    panelSurface = ObsidianSurface,
    elevatedSurface = ObsidianElevated,
    cardSurface = ObsidianCard,
    borderSubtle = ObsidianBorder,
    bullGreen = BullEmerald,
    bullGreenBg = BullEmeraldDim,
    bearRed = BearCrimson,
    bearRedBg = BearCrimsonDim,
    markCyan = ElectricCyan,
    markCyanBg = ElectricCyanDim,
    warningAmber = AmberGold,
    warningAmberBg = AmberGoldDim,
    indicatorViolet = VioletIndicator,
    textPrimary = TextPrimary,
    textSecondary = TextSecondary,
    textMuted = TextMuted
)

private val LightTerminalColors = AmanxTerminalColors(
    voidBg = LightBg,
    panelSurface = LightSurface,
    elevatedSurface = LightElevated,
    cardSurface = LightSurface,
    borderSubtle = LightBorder,
    bullGreen = Color(0xFF00A870),
    bullGreenBg = Color(0x1F00A870),
    bearRed = Color(0xFFD9304E),
    bearRedBg = Color(0x1FD9304E),
    markCyan = Color(0xFF0288D1),
    markCyanBg = Color(0x1F0288D1),
    warningAmber = Color(0xFFD97706),
    warningAmberBg = Color(0x1FD97706),
    indicatorViolet = Color(0xFF7C3AED),
    textPrimary = LightTextPrimary,
    textSecondary = LightTextSecondary,
    textMuted = Color(0xFF7B8AA4)
)

val LocalAmanxColors = staticCompositionLocalOf { DarkTerminalColors }

private val AmanxDarkColorScheme = darkColorScheme(
    primary = ElectricCyan,
    onPrimary = ObsidianVoid,
    primaryContainer = ObsidianElevated,
    onPrimaryContainer = TextPrimary,
    secondary = BullEmerald,
    onSecondary = ObsidianVoid,
    secondaryContainer = BullEmeraldDim,
    onSecondaryContainer = BullEmerald,
    tertiary = AmberGold,
    onTertiary = ObsidianVoid,
    background = ObsidianVoid,
    onBackground = TextPrimary,
    surface = ObsidianSurface,
    onSurface = TextPrimary,
    surfaceVariant = ObsidianElevated,
    onSurfaceVariant = TextSecondary,
    outline = ObsidianBorder,
    error = BearCrimson,
    onError = Color.White,
    errorContainer = BearCrimsonDim,
    onErrorContainer = BearCrimson
)

private val AmanxLightColorScheme = lightColorScheme(
    primary = Color(0xFF0288D1),
    onPrimary = Color.White,
    primaryContainer = LightElevated,
    onPrimaryContainer = LightTextPrimary,
    secondary = Color(0xFF00A870),
    onSecondary = Color.White,
    tertiary = Color(0xFFD97706),
    background = LightBg,
    onBackground = LightTextPrimary,
    surface = LightSurface,
    onSurface = LightTextPrimary,
    surfaceVariant = LightElevated,
    onSurfaceVariant = LightTextSecondary,
    outline = LightBorder,
    error = Color(0xFFD9304E),
    onError = Color.White
)

private val AmanxShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

@Composable
fun AmanxTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) AmanxDarkColorScheme else AmanxLightColorScheme
    val terminalColors = if (darkTheme) DarkTerminalColors else LightTerminalColors

    CompositionLocalProvider(LocalAmanxColors provides terminalColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = AmanxTypography,
            shapes = AmanxShapes,
            content = content
        )
    }
}
