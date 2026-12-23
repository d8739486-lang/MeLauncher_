package com.el_launcher.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.platform.Font
import androidx.compose.ui.unit.sp
import com.el_launcher.service.ResourceService
import java.io.File

val MinecraftFontFamily: FontFamily get() = ResourceService.minecraftFontFamily

object MinecraftColors {
    val Background: Color get() = ThemeManager.current.background
    val PanelBg: Color get() = ThemeManager.current.panelBg
    val PanelBorderTopLeft: Color get() = ThemeManager.current.panelBorderTopLeft
    val PanelBorderBottomRight: Color get() = ThemeManager.current.panelBorderBottomRight

    val TextWhite: Color get() = ThemeManager.current.textWhite
    val TextGray: Color get() = ThemeManager.current.textGray
    val TextShadow: Color get() = ThemeManager.current.textShadow

    // Classic Gray Button
    val ButtonGray: Color get() = ThemeManager.current.buttonGray
    val ButtonGrayHover: Color get() = ThemeManager.current.buttonGrayHover
    val ButtonGrayBorderLight: Color get() = ThemeManager.current.buttonGrayBorderLight
    val ButtonGrayBorderDark: Color get() = ThemeManager.current.buttonGrayBorderDark

    // Green Play Button
    val PlayGreen: Color get() = ThemeManager.current.playGreen
    val PlayGreenHover: Color get() = ThemeManager.current.playGreenHover
    val PlayGreenBorderLight: Color get() = ThemeManager.current.playGreenBorderLight
    val PlayGreenBorderDark: Color get() = ThemeManager.current.playGreenBorderDark
}

object MinecraftTypography {
    val Header = TextStyle(
        fontFamily = MinecraftFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        color = MinecraftColors.TextWhite
    )
    val SubHeader = TextStyle(
        fontFamily = MinecraftFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 17.sp,
        color = MinecraftColors.TextWhite
    )
    val Body = TextStyle(
        fontFamily = MinecraftFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 15.sp,
        color = MinecraftColors.TextWhite
    )
    val Caption = TextStyle(
        fontFamily = MinecraftFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 13.sp,
        color = MinecraftColors.TextGray
    )
    val ButtonText = TextStyle(
        fontFamily = MinecraftFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 17.sp,
        color = MinecraftColors.TextWhite
    )
}
