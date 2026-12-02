package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.example.domain.model.AppThemeMode

private val LightColors = lightColorScheme(
    primary = TealDeep,
    onPrimary = Color.White,
    primaryContainer = TealContainerLight,
    onPrimaryContainer = Color(0xFF00201C),
    secondary = CobaltSignal,
    onSecondary = Color.White,
    secondaryContainer = CobaltContainerLight,
    onSecondaryContainer = Color(0xFF0F254A),
    tertiary = AmberSim2,
    onTertiary = Color.White,
    tertiaryContainer = AmberContainerLight,
    onTertiaryContainer = Color(0xFF3A2100),
    background = LightBackground,
    onBackground = LightOnSurface,
    surface = LightSurface,
    onSurface = LightOnSurface,
    surfaceVariant = LightSurfaceVariant,
    onSurfaceVariant = LightOnSurfaceVariant,
    error = CrimsonRecord,
    onError = Color.White
)

private val DarkColors = darkColorScheme(
    primary = TealPulse,
    onPrimary = Color(0xFF002A24),
    primaryContainer = TealContainerDark,
    onPrimaryContainer = TealContainerLight,
    secondary = CobaltSignal,
    onSecondary = Color.White,
    secondaryContainer = CobaltContainerDark,
    onSecondaryContainer = CobaltContainerLight,
    tertiary = AmberSim2,
    onTertiary = Color(0xFF2B1800),
    tertiaryContainer = AmberContainerDark,
    onTertiaryContainer = AmberContainerLight,
    background = DarkBackground,
    onBackground = DarkOnSurface,
    surface = DarkSurface,
    onSurface = DarkOnSurface,
    surfaceVariant = DarkSurfaceVariant,
    onSurfaceVariant = DarkOnSurfaceVariant,
    error = CrimsonRecord,
    onError = Color.White
)

private val AmoledColors = darkColorScheme(
    primary = TealPulse,
    onPrimary = Color(0xFF002A24),
    primaryContainer = TealContainerDark,
    onPrimaryContainer = TealContainerLight,
    secondary = CobaltSignal,
    onSecondary = Color.White,
    secondaryContainer = CobaltContainerDark,
    onSecondaryContainer = CobaltContainerLight,
    tertiary = AmberSim2,
    onTertiary = Color(0xFF2B1800),
    tertiaryContainer = AmberContainerDark,
    onTertiaryContainer = AmberContainerLight,
    background = AmoledBackground,
    onBackground = DarkOnSurface,
    surface = AmoledSurface,
    onSurface = DarkOnSurface,
    surfaceVariant = AmoledSurfaceVariant,
    onSurfaceVariant = DarkOnSurfaceVariant,
    error = CrimsonRecord,
    onError = Color.White
)

@Composable
fun NihadCallerTheme(
    themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    content: @Composable () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    val colors = when (themeMode) {
        AppThemeMode.SYSTEM -> if (systemDark) DarkColors else LightColors
        AppThemeMode.LIGHT -> LightColors
        AppThemeMode.DARK -> DarkColors
        AppThemeMode.AMOLED_BLACK -> AmoledColors
    }

    MaterialTheme(
        colorScheme = colors,
        typography = NihadTypography,
        content = content
    )
}
