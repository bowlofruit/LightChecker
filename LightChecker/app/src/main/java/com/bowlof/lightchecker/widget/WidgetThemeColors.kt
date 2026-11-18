package com.bowlof.lightchecker.widget

import androidx.compose.ui.graphics.Color
import androidx.glance.color.ColorProvider
import androidx.glance.unit.ColorProvider
import com.bowlof.lightchecker.domain.model.AppThemeConfig
import com.bowlof.lightchecker.domain.model.ThemeMode
import com.bowlof.lightchecker.domain.model.ThemePalette

internal data class WidgetThemeColors(
    val background: ColorProvider,
    val chipBackground: ColorProvider,
    val pastBackground: ColorProvider,
    val activeBackground: ColorProvider,
    val cityText: ColorProvider,
    val slotText: ColorProvider,
    val pastText: ColorProvider,
    val badgeBackground: ColorProvider,
    val badgeText: ColorProvider,
    val toggleText: ColorProvider,
)

private data class WidgetPalettePair(
    val background: Color,
    val chipBackground: Color,
    val pastBackground: Color,
    val activeBackground: Color,
    val cityText: Color,
    val slotText: Color,
    val pastText: Color,
    val badgeBackground: Color,
    val badgeText: Color,
    val toggleText: Color,
)

internal fun resolveWidgetColors(config: AppThemeConfig): WidgetThemeColors {
    val lightPair = lightPalettePair(config.palette)
    val darkPair = darkPalettePair(config.palette)

    fun pairProvider(pick: (WidgetPalettePair) -> Color): ColorProvider = when (config.mode) {
        ThemeMode.LIGHT -> ColorProvider(pick(lightPair), pick(lightPair))
        ThemeMode.DARK -> ColorProvider(pick(darkPair), pick(darkPair))
        ThemeMode.SYSTEM -> ColorProvider(pick(lightPair), pick(darkPair))
    }

    return WidgetThemeColors(
        background = pairProvider { it.background },
        chipBackground = pairProvider { it.chipBackground },
        pastBackground = pairProvider { it.pastBackground },
        activeBackground = pairProvider { it.activeBackground },
        cityText = pairProvider { it.cityText },
        slotText = pairProvider { it.slotText },
        pastText = pairProvider { it.pastText },
        badgeBackground = pairProvider { it.badgeBackground },
        badgeText = pairProvider { it.badgeText },
        toggleText = pairProvider { it.toggleText },
    )
}

private fun lightPalettePair(palette: ThemePalette): WidgetPalettePair {
    val pastText = Color(0xFF7A808A)
    val pastBg = Color(0xFFECEFF3)
    val activeBg = Color(0xFFDC2626)
    val slotText = Color(0xFF0F172A)

    return when (palette) {
        ThemePalette.OCEAN -> WidgetPalettePair(
            background = Color(0xFFF0F9FF),
            chipBackground = Color(0xFFE0F2FE),
            pastBackground = pastBg,
            activeBackground = activeBg,
            cityText = Color(0xFF0C4A6E),
            slotText = slotText,
            pastText = pastText,
            badgeBackground = Color(0xFF0284C7),
            badgeText = Color.White,
            toggleText = Color(0xFF0369A1),
        )
        ThemePalette.EMERALD -> WidgetPalettePair(
            background = Color(0xFFECFDF5),
            chipBackground = Color(0xFFD1FAE5),
            pastBackground = pastBg,
            activeBackground = activeBg,
            cityText = Color(0xFF064E3B),
            slotText = slotText,
            pastText = pastText,
            badgeBackground = Color(0xFF059669),
            badgeText = Color.White,
            toggleText = Color(0xFF047857),
        )
        ThemePalette.LAVENDER -> WidgetPalettePair(
            background = Color(0xFFF5F3FF),
            chipBackground = Color(0xFFEDE9FE),
            pastBackground = pastBg,
            activeBackground = activeBg,
            cityText = Color(0xFF4C1D95),
            slotText = slotText,
            pastText = pastText,
            badgeBackground = Color(0xFF7C3AED),
            badgeText = Color.White,
            toggleText = Color(0xFF6D28D9),
        )
        ThemePalette.AMBER, ThemePalette.DYNAMIC -> WidgetPalettePair(
            background = Color(0xFFF8FAFC),
            chipBackground = Color(0xFFE2E8F0),
            pastBackground = pastBg,
            activeBackground = activeBg,
            cityText = slotText,
            slotText = slotText,
            pastText = pastText,
            badgeBackground = Color(0xFFFBBF24),
            badgeText = Color(0xFF111827),
            toggleText = Color(0xFFB45309),
        )
    }
}

private fun darkPalettePair(palette: ThemePalette): WidgetPalettePair {
    val pastText = Color(0xFF848994)
    val activeBg = Color(0xFF991B1B)

    return when (palette) {
        ThemePalette.OCEAN -> WidgetPalettePair(
            background = Color(0xFF0F172A),
            chipBackground = Color(0xFF1E293B),
            pastBackground = Color(0xFF131B29),
            activeBackground = activeBg,
            cityText = Color.White,
            slotText = Color.White,
            pastText = pastText,
            badgeBackground = Color(0xFF38BDF8),
            badgeText = Color(0xFF082F49),
            toggleText = Color(0xFF38BDF8),
        )
        ThemePalette.EMERALD -> WidgetPalettePair(
            background = Color(0xFF111815),
            chipBackground = Color(0xFF1E2923),
            pastBackground = Color(0xFF141C18),
            activeBackground = activeBg,
            cityText = Color.White,
            slotText = Color.White,
            pastText = pastText,
            badgeBackground = Color(0xFF34D399),
            badgeText = Color(0xFF022C22),
            toggleText = Color(0xFF34D399),
        )
        ThemePalette.LAVENDER -> WidgetPalettePair(
            background = Color(0xFF16131D),
            chipBackground = Color(0xFF252033),
            pastBackground = Color(0xFF191622),
            activeBackground = activeBg,
            cityText = Color.White,
            slotText = Color.White,
            pastText = pastText,
            badgeBackground = Color(0xFFA78BFA),
            badgeText = Color(0xFF2E1065),
            toggleText = Color(0xFFA78BFA),
        )
        ThemePalette.AMBER, ThemePalette.DYNAMIC -> WidgetPalettePair(
            background = Color(0xFF1C1917),
            chipBackground = Color(0xFF292524),
            pastBackground = Color(0xFF161514),
            activeBackground = activeBg,
            cityText = Color.White,
            slotText = Color.White,
            pastText = pastText,
            badgeBackground = Color(0xFFFBBF24),
            badgeText = Color(0xFF111827),
            toggleText = Color(0xFFF59E0B),
        )
    }
}
