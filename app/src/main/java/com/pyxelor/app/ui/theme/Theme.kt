package com.pyxelor.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import com.pyxelor.app.ui.i18n.AppLanguage
import com.pyxelor.app.ui.i18n.EnglishStrings
import com.pyxelor.app.ui.i18n.LocalAppLanguage
import com.pyxelor.app.ui.i18n.LocalAppStrings
import com.pyxelor.app.ui.i18n.PersianStrings

val LocalPyxelorColors = staticCompositionLocalOf { PyxelorDarkPalette }

@Composable
fun PyxelorTheme(
    darkTheme: Boolean = true,
    language: AppLanguage = AppLanguage.ENGLISH,
    content: @Composable () -> Unit
) {
    val palette = if (darkTheme) PyxelorDarkPalette else PyxelorLightPalette
    val colorScheme = if (darkTheme) {
        darkColorScheme(
            background = palette.background,
            surface = palette.surface,
            surfaceVariant = palette.elevated,
            primary = palette.accent,
            onPrimary = palette.onAccent,
            onBackground = palette.textPrimary,
            onSurface = palette.textPrimary,
            onSurfaceVariant = palette.textSecondary,
            outline = palette.border,
            error = palette.diffRemoved
        )
    } else {
        lightColorScheme(
            background = palette.background,
            surface = palette.surface,
            surfaceVariant = palette.elevated,
            primary = palette.accent,
            onPrimary = palette.onAccent,
            onBackground = palette.textPrimary,
            onSurface = palette.textPrimary,
            onSurfaceVariant = palette.textSecondary,
            outline = palette.border,
            error = palette.diffRemoved
        )
    }

    val strings = if (language == AppLanguage.PERSIAN) PersianStrings else EnglishStrings
    val direction = if (language == AppLanguage.PERSIAN) LayoutDirection.Rtl else LayoutDirection.Ltr

    CompositionLocalProvider(
        LocalPyxelorColors provides palette,
        LocalAppStrings provides strings,
        LocalAppLanguage provides language,
        LocalLayoutDirection provides direction
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = PyxelorTypography,
            content = content
        )
    }
}
