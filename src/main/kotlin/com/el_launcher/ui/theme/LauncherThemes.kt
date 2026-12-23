package com.el_launcher.ui.theme

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color

enum class LauncherThemeId(val displayName: String) {
    DEFAULT("Дефолтная")
}

data class LauncherThemePalette(
    val id: LauncherThemeId,
    val background: Color,
    val panelBg: Color,
    val panelBorderTopLeft: Color,
    val panelBorderBottomRight: Color,
    val textWhite: Color,
    val textGray: Color,
    val textShadow: Color,
    val buttonGray: Color,
    val buttonGrayHover: Color,
    val buttonGrayBorderLight: Color,
    val buttonGrayBorderDark: Color,
    val playGreen: Color,
    val playGreenHover: Color,
    val playGreenBorderLight: Color,
    val playGreenBorderDark: Color,
    val snowEnabled: Boolean = false,
    val iconPath: String = "icons/icon.png"
)

object LauncherThemes {
    val Default = LauncherThemePalette(
        id = LauncherThemeId.DEFAULT,
        background = Color(0xFF1B1918),
        panelBg = Color(0xFF282523),
        panelBorderTopLeft = Color(0xFF48423E),
        panelBorderBottomRight = Color(0xFF141312),
        textWhite = Color(0xFFFFFFFF),
        textGray = Color(0xFFAAAAAA),
        textShadow = Color(0xFF3F3F3F),
        buttonGray = Color(0xFF4E4E4E),
        buttonGrayHover = Color(0xFF5A5A5A),
        buttonGrayBorderLight = Color(0xFF707070),
        buttonGrayBorderDark = Color(0xFF202020),
        playGreen = Color(0xFF2E7D32),
        playGreenHover = Color(0xFF388E3C),
        playGreenBorderLight = Color(0xFF4CAF50),
        playGreenBorderDark = Color(0xFF1B5E20),
        snowEnabled = false,
        iconPath = "icons/icon.png"
    )

    val all: Map<LauncherThemeId, LauncherThemePalette> = mapOf(
        LauncherThemeId.DEFAULT to Default
    )
}

object ThemeManager {
    var currentThemeId by mutableStateOf(LauncherThemeId.DEFAULT)

    val current: LauncherThemePalette
        get() = LauncherThemes.all[currentThemeId] ?: LauncherThemes.Default

    val isWinter: Boolean = false
}

fun themed(c: Color): Color = c
