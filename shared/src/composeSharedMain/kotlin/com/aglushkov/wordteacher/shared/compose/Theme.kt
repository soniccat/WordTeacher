package com.aglushkov.wordteacher.shared.compose

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material.MaterialTheme
import androidx.compose.material.darkColors
import androidx.compose.material.lightColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import com.aglushkov.wordteacher.shared.di.LocalIsDarkTheme
import com.aglushkov.wordteacher.shared.di.LocalIsDebug
import com.aglushkov.wordteacher.shared.general.*

val DarkColorPalette = darkColors(
    primary = primaryDark,
    primaryVariant = primaryVariantDark,
    secondary = secondaryDark,
    onSecondary = Color.Black,
    surface = Color(0xFF2F2F2F),
)

val LightColorPalette = lightColors(
    primary = primaryLight,
    primaryVariant = primaryVariantLight,
    secondary = secondaryLight,
    onSecondary = Color.White,
    background = Color(0xFFFAFBFA),

    /* Other default colors to override
    background = Color.White,
    surface = Color.White,
    onPrimary = Color.White,
    onSecondary = Color.Black,
    onBackground = Color.Black,
    onSurface = Color.Black,
    */
)

data class ExtendedColors(
    val blockTitle: Color,
    val listTitle: Color,
    val listSubtitle: Color,
    val sectionBackground: Color,
    val sectionBorder: Color,

    val hitBackground: Color,
    val hitBorder: Color,
    val hintTextColor: Color,
)

val LightExtendedColors = ExtendedColors(
    blockTitle = primary22Light,
    listTitle = primary22Light,
    listSubtitle = primary15Light,
    sectionBackground = primary3Light,
    sectionBorder = primary10Light,

    hitBackground = primary6Light,
    hitBorder = primary10Light,
    hintTextColor = primary15Light,
)

val DarkExtendedColors = ExtendedColors(
    blockTitle = primary22Light,
    listTitle = primary22Light,
    listSubtitle = primary15Light,
    sectionBackground = primary3Light,
    sectionBorder = primary10Light,

    hitBackground = primary6Light,
    hitBorder = primary10Light,
    hintTextColor = primary15Light,
)

@Composable
fun ComposeAppTheme(
    isDebug: Boolean = false,
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colors = if (darkTheme) {
        DarkColorPalette
    } else {
        LightColorPalette
    }
    val extendedColors = if (darkTheme) {
        DarkExtendedColors
    } else {
        LightExtendedColors
    }

    CompositionLocalProvider(
        LocalIsDebug provides isDebug,
        LocalIsDarkTheme provides darkTheme,
        LocalAppTypography provides AppTypography().initStylesFromResources(colors, extendedColors),
        LocalExtendedColors provides extendedColors,
    ) {
        MaterialTheme(
            colors = colors,
            typography = materialTypography,
            shapes = shapes,
            content = content
        )
    }
}

val LocalExtendedColors = staticCompositionLocalOf { LightExtendedColors }
