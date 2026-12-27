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
    primary = primary17Light,
    primaryVariant = primaryVariantLight,
    secondary = secondaryLight,
    onPrimary = primary25Light,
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
    val barDivider: Color,
    val bottomBarText: Color,
    val bottomBarSelectedText: Color,
    val bottomBarSelectedBg: Color,

    val blockTitle: Color,
    val listTitle: Color,
    val listSubtitle: Color,
    val listDivider: Color,

    val sectionBackgroundPrimary: Color,
    val sectionBorderPrimary: Color,
    val sectionBackground: Color,
    val sectionBorder: Color,

    val chipSelectedBg: Color,
    val chipBg: Color,
    val chipTextSelected: Color,
    val chipText: Color,

    val buttonBg: Color,
    val buttonText: Color,
    val downloadButtonBg: Color,
    val downloadButtonIcon: Color,

    val hintBackgroundPrimary: Color,
    val hintBorderPrimary: Color,
    val hintBackground: Color,
    val hintBorder: Color,
    val hintTextColor: Color,

    val cardSetProgressBg: Color,
    val cardSetProgressCurrent: Color,
)

val LightExtendedColors = ExtendedColors(
    barDivider = primary18Light,
    bottomBarText = primary26Light,
    bottomBarSelectedText = Color.White,
    bottomBarSelectedBg = primary22Light,

    blockTitle = primary23Light,
    listTitle = primary23Light,
    listSubtitle = primary15Light,
    listDivider = primary11Light,

    sectionBackgroundPrimary = primary3Light,
    sectionBorderPrimary = primary10Light,
    sectionBackground = Color.White,
    sectionBorder = primary9Light,

    chipSelectedBg = primary12Light,
    chipBg = primary4Light,
    chipTextSelected = primary24Light,
    chipText = primary15Light,

    buttonBg = primary21Light,
    buttonText = Color.White,
    downloadButtonBg = primary5Light,
    downloadButtonIcon = secondary2,

    hintBackgroundPrimary = primary6Light,
    hintBorderPrimary = primary10Light,
    hintBackground = primary2Light,
    hintBorder = primary10Light,
    hintTextColor = primary15Light,

    cardSetProgressBg = primary13Light,
    cardSetProgressCurrent = primary17Light,
)

val DarkExtendedColors = ExtendedColors(
    barDivider = primary18Light,
    bottomBarText = primary26Light,
    bottomBarSelectedText = Color.White,
    bottomBarSelectedBg = primary22Light,

    blockTitle = primary23Light,
    listTitle = primary23Light,
    listSubtitle = primary15Light,
    listDivider = primary11Light,

    sectionBackgroundPrimary = primary3Light,
    sectionBorderPrimary = primary10Light,
    sectionBackground = Color.White,
    sectionBorder = primary9Light,

    chipSelectedBg = primary12Light,
    chipBg = primary4Light,
    chipTextSelected = primary24Light,
    chipText = primary15Light,

    buttonBg = primary21Light,
    buttonText = Color.White,
    downloadButtonBg = primary5Light,
    downloadButtonIcon = secondary2,

    hintBackgroundPrimary = primary6Light,
    hintBorderPrimary = primary10Light,
    hintBackground = primary2Light,
    hintBorder = primary10Light,
    hintTextColor = primary15Light,

    cardSetProgressBg = primary13Light,
    cardSetProgressCurrent = primary17Light,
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
