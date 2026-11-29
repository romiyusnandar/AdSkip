package com.ryudev.adskip.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

@Immutable
data class IosColors(
    val groupedBackground: Color,
    val cardBackground: Color,
    val tertiaryFill: Color,
    val quaternaryFill: Color,
    val separator: Color,
    val labelPrimary: Color,
    val labelSecondary: Color,
    val labelTertiary: Color,
    val blue: Color,
    val green: Color,
    val red: Color,
    val orange: Color,
    val indigo: Color,
    val tabBarBackground: Color,
    val isDark: Boolean
)

private val LightIosColors = IosColors(
    groupedBackground = IosGroupedBackgroundLight,
    cardBackground = IosSecondaryGroupedLight,
    tertiaryFill = IosTertiaryFillLight,
    quaternaryFill = IosQuaternaryFillLight,
    separator = IosSeparatorLight,
    labelPrimary = IosLabelPrimaryLight,
    labelSecondary = IosLabelSecondaryLight,
    labelTertiary = IosLabelTertiaryLight,
    blue = IosBlueLight,
    green = IosGreenLight,
    red = IosRedLight,
    orange = IosOrangeLight,
    indigo = IosIndigoLight,
    tabBarBackground = Color(0xF2F9F9F9),
    isDark = false
)

private val DarkIosColors = IosColors(
    groupedBackground = IosGroupedBackgroundDark,
    cardBackground = IosSecondaryGroupedDark,
    tertiaryFill = IosTertiaryFillDark,
    quaternaryFill = IosQuaternaryFillDark,
    separator = IosSeparatorDark,
    labelPrimary = IosLabelPrimaryDark,
    labelSecondary = IosLabelSecondaryDark,
    labelTertiary = IosLabelTertiaryDark,
    blue = IosBlueDark,
    green = IosGreenDark,
    red = IosRedDark,
    orange = IosOrangeDark,
    indigo = IosIndigoDark,
    tabBarBackground = Color(0xEB161618),
    isDark = true
)

val LocalIosColors = staticCompositionLocalOf { LightIosColors }

object IosTheme {
    val colors: IosColors
        @Composable
        get() = LocalIosColors.current
}

private val DarkColorScheme = darkColorScheme(
    primary = IosBlueDark,
    onPrimary = Color.White,
    primaryContainer = Color(0xFF1A2B45),
    onPrimaryContainer = IosBlueDark,
    secondary = IosGreenDark,
    onSecondary = Color.Black,
    secondaryContainer = IosSecondaryGroupedDark,
    onSecondaryContainer = IosLabelPrimaryDark,
    tertiary = IosOrangeDark,
    onTertiary = Color.Black,
    error = IosRedDark,
    onError = Color.White,
    background = IosGroupedBackgroundDark,
    onBackground = IosLabelPrimaryDark,
    surface = IosSecondaryGroupedDark,
    onSurface = IosLabelPrimaryDark,
    surfaceVariant = IosTertiaryFillDark,
    onSurfaceVariant = IosLabelSecondaryDark,
    outline = IosSeparatorDark
)

private val LightColorScheme = lightColorScheme(
    primary = IosBlueLight,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE5F1FF),
    onPrimaryContainer = IosBlueLight,
    secondary = IosGreenLight,
    onSecondary = Color.White,
    secondaryContainer = IosSecondaryGroupedLight,
    onSecondaryContainer = IosLabelPrimaryLight,
    tertiary = IosOrangeLight,
    onTertiary = Color.White,
    error = IosRedLight,
    onError = Color.White,
    background = IosGroupedBackgroundLight,
    onBackground = IosLabelPrimaryLight,
    surface = IosSecondaryGroupedLight,
    onSurface = IosLabelPrimaryLight,
    surfaceVariant = IosTertiaryFillLight,
    onSurfaceVariant = IosLabelSecondaryLight,
    outline = IosSeparatorLight
)

@Composable
fun AdSkipTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    val iosColors = if (darkTheme) DarkIosColors else LightIosColors

    CompositionLocalProvider(LocalIosColors provides iosColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            content = content
        )
    }
}
