package com.bowlof.lightchecker.ui.theme

import android.os.Build
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import com.bowlof.lightchecker.domain.model.AppThemeConfig
import com.bowlof.lightchecker.domain.model.ThemeMode
import com.bowlof.lightchecker.domain.model.ThemePalette
import android.graphics.Color as AndroidColor

private val AmberLightScheme = lightColorScheme(
    primary = Amber500,
    onPrimary = Color.White,
    primaryContainer = Amber50,
    onPrimaryContainer = DarkBlue,
    secondary = DarkBlue,
    onSecondary = Color.White,
    secondaryContainer = SecondaryContainerLight,
    onSecondaryContainer = DarkBlue,
    tertiary = Teal600,
    onTertiary = Color.White,
    error = Red600,
    onError = Color.White,
    surface = Color.White,
    onSurface = OnSurfaceLight,
    surfaceVariant = SurfaceVariantLight,
    onSurfaceVariant = OnSurfaceVariantLight,
    outline = OutlineLight,
    background = Color.White,
    onBackground = OnSurfaceLight,
)

private val AmberDarkScheme = darkColorScheme(
    primary = Amber400,
    onPrimary = Stone900,
    primaryContainer = PrimaryContainerDark,
    onPrimaryContainer = Amber50,
    secondary = Blue300,
    onSecondary = Stone900,
    secondaryContainer = SecondaryContainerDark,
    onSecondaryContainer = SecondaryContainerLight,
    tertiary = TealDark,
    onTertiary = Stone900,
    error = Red500,
    onError = Stone900,
    surface = Stone900,
    onSurface = OnSurfaceDark,
    surfaceVariant = OnSurfaceVariantLight,
    onSurfaceVariant = OnSurfaceVariantDark,
    outline = OutlineDark,
    background = Stone950,
    onBackground = OnSurfaceDark,
)

private val OceanLightScheme = lightColorScheme(
    primary = OceanPrimaryLight,
    onPrimary = Color.White,
    primaryContainer = OceanContainerLight,
    onPrimaryContainer = OceanOnContainerLight,
    secondary = Teal600,
    onSecondary = Color.White,
    secondaryContainer = SecondaryContainerLight,
    onSecondaryContainer = OceanOnContainerLight,
    error = Red600,
    onError = Color.White,
    surface = Color.White,
    onSurface = OnSurfaceLight,
    surfaceVariant = OceanSurfaceVariantLight,
    onSurfaceVariant = OceanOnContainerLight,
    outline = OutlineLight,
    background = Color.White,
    onBackground = OnSurfaceLight,
)

private val OceanDarkScheme = darkColorScheme(
    primary = OceanPrimaryDark,
    onPrimary = OceanBackgroundDark,
    primaryContainer = OceanContainerDark,
    onPrimaryContainer = OceanContainerLight,
    secondary = TealDark,
    onSecondary = OceanBackgroundDark,
    secondaryContainer = SecondaryContainerDark,
    onSecondaryContainer = OceanContainerLight,
    error = Red500,
    onError = Stone900,
    surface = OceanSurfaceDark,
    onSurface = OnSurfaceDark,
    surfaceVariant = OceanSurfaceVariantDark,
    onSurfaceVariant = OnSurfaceVariantDark,
    outline = OutlineDark,
    background = OceanBackgroundDark,
    onBackground = OnSurfaceDark,
)

private val EmeraldLightScheme = lightColorScheme(
    primary = EmeraldPrimaryLight,
    onPrimary = Color.White,
    primaryContainer = EmeraldContainerLight,
    onPrimaryContainer = EmeraldOnContainerLight,
    secondary = Teal600,
    onSecondary = Color.White,
    secondaryContainer = EmeraldContainerLight,
    onSecondaryContainer = EmeraldOnContainerLight,
    error = Red600,
    onError = Color.White,
    surface = Color.White,
    onSurface = OnSurfaceLight,
    surfaceVariant = EmeraldSurfaceVariantLight,
    onSurfaceVariant = EmeraldOnContainerLight,
    outline = OutlineLight,
    background = Color.White,
    onBackground = OnSurfaceLight,
)

private val EmeraldDarkScheme = darkColorScheme(
    primary = EmeraldPrimaryDark,
    onPrimary = EmeraldBackgroundDark,
    primaryContainer = EmeraldContainerDark,
    onPrimaryContainer = EmeraldContainerLight,
    secondary = TealDark,
    onSecondary = EmeraldBackgroundDark,
    secondaryContainer = EmeraldContainerDark,
    onSecondaryContainer = EmeraldContainerLight,
    error = Red500,
    onError = Stone900,
    surface = EmeraldSurfaceDark,
    onSurface = OnSurfaceDark,
    surfaceVariant = EmeraldSurfaceVariantDark,
    onSurfaceVariant = OnSurfaceVariantDark,
    outline = OutlineDark,
    background = EmeraldBackgroundDark,
    onBackground = OnSurfaceDark,
)

private val LavenderLightScheme = lightColorScheme(
    primary = LavenderPrimaryLight,
    onPrimary = Color.White,
    primaryContainer = LavenderContainerLight,
    onPrimaryContainer = LavenderOnContainerLight,
    secondary = DarkBlue,
    onSecondary = Color.White,
    secondaryContainer = LavenderContainerLight,
    onSecondaryContainer = LavenderOnContainerLight,
    error = Red600,
    onError = Color.White,
    surface = Color.White,
    onSurface = OnSurfaceLight,
    surfaceVariant = LavenderSurfaceVariantLight,
    onSurfaceVariant = LavenderOnContainerLight,
    outline = OutlineLight,
    background = Color.White,
    onBackground = OnSurfaceLight,
)

private val LavenderDarkScheme = darkColorScheme(
    primary = LavenderPrimaryDark,
    onPrimary = LavenderBackgroundDark,
    primaryContainer = LavenderContainerDark,
    onPrimaryContainer = LavenderContainerLight,
    secondary = Blue300,
    onSecondary = LavenderBackgroundDark,
    secondaryContainer = LavenderContainerDark,
    onSecondaryContainer = LavenderContainerLight,
    error = Red500,
    onError = Stone900,
    surface = LavenderSurfaceDark,
    onSurface = OnSurfaceDark,
    surfaceVariant = LavenderSurfaceVariantDark,
    onSurfaceVariant = OnSurfaceVariantDark,
    outline = OutlineDark,
    background = LavenderBackgroundDark,
    onBackground = OnSurfaceDark,
)

@Composable
fun isAppDarkTheme(mode: ThemeMode): Boolean = when (mode) {
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
    ThemeMode.LIGHT -> false
    ThemeMode.DARK -> true
}

@Composable
fun ComponentActivity.SyncSystemBarsEffect(darkTheme: Boolean) {
    LaunchedEffect(darkTheme) {
        enableEdgeToEdge(
            statusBarStyle = if (darkTheme) {
                SystemBarStyle.dark(AndroidColor.TRANSPARENT)
            } else {
                SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
            },
            navigationBarStyle = if (darkTheme) {
                SystemBarStyle.dark(AndroidColor.TRANSPARENT)
            } else {
                SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
            },
        )
    }
}

/** App-wide Material 3 theme supporting configurable mode (System/Light/Dark) and color palettes. */
@Composable
fun LightCheckerTheme(
    themeConfig: AppThemeConfig = AppThemeConfig(),
    content: @Composable () -> Unit,
) {
    val darkTheme = isAppDarkTheme(themeConfig.mode)
    val colorScheme = resolveColorScheme(themeConfig.palette, darkTheme)

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        shapes = Shapes,
        content = content,
    )
}

@Composable
private fun resolveColorScheme(palette: ThemePalette, darkTheme: Boolean): ColorScheme {
    if (palette == ThemePalette.DYNAMIC && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val context = LocalContext.current
        return if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    }
    return when (palette) {
        ThemePalette.AMBER, ThemePalette.DYNAMIC -> if (darkTheme) AmberDarkScheme else AmberLightScheme
        ThemePalette.OCEAN -> if (darkTheme) OceanDarkScheme else OceanLightScheme
        ThemePalette.EMERALD -> if (darkTheme) EmeraldDarkScheme else EmeraldLightScheme
        ThemePalette.LAVENDER -> if (darkTheme) LavenderDarkScheme else LavenderLightScheme
    }
}
