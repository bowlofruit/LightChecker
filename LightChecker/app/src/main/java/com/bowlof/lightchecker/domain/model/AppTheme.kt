package com.bowlof.lightchecker.domain.model

enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK,
}

enum class ThemePalette {
    AMBER,
    OCEAN,
    EMERALD,
    LAVENDER,
    DYNAMIC,
}

data class AppThemeConfig(
    val mode: ThemeMode = ThemeMode.SYSTEM,
    val palette: ThemePalette = ThemePalette.AMBER,
)
