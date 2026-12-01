package com.pyxelor.app.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

@Immutable
data class PyxelorColorPalette(
    val isDark: Boolean = true,
    val background: Color = Color(0xFF0D1117),
    val surface: Color = Color(0xFF161B22),
    val elevated: Color = Color(0xFF21262D),
    val border: Color = Color(0xFF30363D),
    val textPrimary: Color = Color(0xFFF0F6FC),
    val textSecondary: Color = Color(0xFFB1BAC4),
    val accent: Color = Color(0xFF58A6FF),
    val onAccent: Color = Color(0xFF0D1117),
    val accentSoft: Color = Color(0x2B58A6FF),
    val diffAdded: Color = Color(0xFF3FB950),
    val diffAddedBg: Color = Color(0xFF132A1E),
    val diffRemoved: Color = Color(0xFFF85149),
    val diffRemovedBg: Color = Color(0xFF301618),
    val diffModified: Color = Color(0xFFD29922),
    val diffModifiedBg: Color = Color(0xFF2B2313),
    val codeBg: Color = Color(0xFF0B0E14)
)

val PyxelorDarkPalette = PyxelorColorPalette(isDark = true)

val PyxelorLightPalette = PyxelorColorPalette(
    isDark = false,
    background = Color(0xFFF6F8FA),
    surface = Color(0xFFFFFFFF),
    elevated = Color(0xFFEAEEF2),
    border = Color(0xFFD0D7DE),
    textPrimary = Color(0xFF1F2328),
    textSecondary = Color(0xFF57606A),
    accent = Color(0xFF0969DA),
    onAccent = Color(0xFFFFFFFF),
    accentSoft = Color(0x1F0969DA),
    diffAdded = Color(0xFF1A7F37),
    diffAddedBg = Color(0xFFDAFBE1),
    diffRemoved = Color(0xFFCF222E),
    diffRemovedBg = Color(0xFFFFEBE9),
    diffModified = Color(0xFF9A6700),
    diffModifiedBg = Color(0xFFFFF8C5),
    codeBg = Color(0xFFF0F3F6)
)
