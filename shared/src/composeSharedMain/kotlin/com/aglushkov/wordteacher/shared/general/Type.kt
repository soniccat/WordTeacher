package com.aglushkov.wordteacher.shared.general

import androidx.compose.material.Colors
import androidx.compose.material.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.aglushkov.wordteacher.shared.compose.ExtendedColors
import org.jetbrains.compose.resources.Font
import wordteacher.shared.generated.resources.DMSans_Bold
import wordteacher.shared.generated.resources.DMSans_Regular
import wordteacher.shared.generated.resources.Manrope_ExtraBold
import wordteacher.shared.generated.resources.Res

// Set of Material typography styles to start with
val materialTypography = Typography(
    body1 = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp
    )
)

@Composable
fun ManropeBoldFontFamily(): FontFamily {
    return FontFamily(
        Font(Res.font.Manrope_ExtraBold, weight = FontWeight.ExtraBold)
    )
}

@Composable
fun DMSansFontFamily(): FontFamily {
    return FontFamily(
        Font(Res.font.DMSans_Regular, weight = FontWeight.Normal)
    )
}

@Composable
fun DMSansBoldFontFamily(): FontFamily {
    return FontFamily(
        Font(Res.font.DMSans_Bold, weight = FontWeight.Bold)
    )
}

data class AppTypography(
    var topbarTitle: TextStyle = TextStyle.Default,

    var listItemTitle: TextStyle = materialTypography.subtitle1,
    var listItemSubtitle: TextStyle = TextStyle.Default,

    var buttonTitle: TextStyle = TextStyle.Default,
    var bottomBarTitle: TextStyle = TextStyle.Default,

    var wordDefinitionTitle: TextStyle = TextStyle.Default,
    var wordDefinitionTranscripton: TextStyle = materialTypography.body2,
    var wordDefinitionProvidedBy: TextStyle = materialTypography.subtitle1,
    var wordDefinitionPartOfSpeech: TextStyle = TextStyle.Default,

    var wordDefinition: TextStyle = materialTypography.body1,
    var wordSynonym: TextStyle = materialTypography.body2,
    var wordExample: TextStyle = materialTypography.body2,
    var wordDefinitionSubHeader: TextStyle = materialTypography.subtitle2,

    var articleTitle: TextStyle = materialTypography.h5,
    var articleDate: TextStyle = TextStyle.Default,
    var articleText: TextStyle = materialTypography.body1,
    var articleSideSheetSection: TextStyle = materialTypography.h5,
    var articleSideSheetItem: TextStyle = materialTypography.body1,

    var noteText: TextStyle = materialTypography.body1,
    var noteDate: TextStyle = TextStyle.Default,
    var notePlaceholder: TextStyle = TextStyle.Default,

    var learningSessionTerm: TextStyle = materialTypography.h5,
    var learningSessionProgress: TextStyle = materialTypography.h5,
    var learningHint: TextStyle = materialTypography.body2,

    var dictConfigTitle: TextStyle = materialTypography.h5,
    var dictParamText: TextStyle = materialTypography.body2,

    var settingsTitle: TextStyle = materialTypography.body1,
    var settingsText: TextStyle = materialTypography.body1,
    var wordFrequency: TextStyle = materialTypography.body2,

    var hintStyle: TextStyle = materialTypography.subtitle1
) {
    @Composable
    fun initStylesFromResources(colors: Colors, extendedColors: ExtendedColors): AppTypography {
        val DMSansBoldFontFamily = DMSansBoldFontFamily()
        val DMSansFontFamily = DMSansFontFamily()
        val ManropeBoldFontFamily = ManropeBoldFontFamily()

        topbarTitle = TextStyle(
            fontFamily = ManropeBoldFontFamily,
            fontSize = 24.sp,
            color = extendedColors.blockTitle,
        )

        listItemTitle = TextStyle(
            fontFamily = DMSansBoldFontFamily,
            fontSize = 17.sp,
            color = extendedColors.listTitle,
        )
        listItemSubtitle = TextStyle(
            fontFamily = DMSansFontFamily,
            fontSize = 15.sp,
            color = extendedColors.listSubtitle,
        )

        buttonTitle = TextStyle(
            fontFamily = DMSansBoldFontFamily,
            fontSize = 15.sp,
            color = extendedColors.buttonText,
        )
        bottomBarTitle = TextStyle(
            fontFamily = DMSansBoldFontFamily,
            fontSize = 13.sp,
            color = extendedColors.bottomBarText,
        )

        settingsTitle = TextStyle(
            fontFamily = DMSansBoldFontFamily,
            fontSize = 22.sp,
            color = extendedColors.blockTitle,
        )

        wordDefinitionTitle = materialTypography.h5.copy(color = colors.secondary)
        wordDefinitionProvidedBy = materialTypography.subtitle2.copy(color = providedByColor)
        wordDefinitionPartOfSpeech = materialTypography.subtitle2//.copy(color = colorResource(MR.colors.word_partOfSpeech))
        articleDate = wordDefinitionProvidedBy
        noteDate = wordDefinitionProvidedBy
        notePlaceholder = noteText.copy(color = colors.secondary)
        learningHint = materialTypography.body2.copy(color = hintColor)

        hintStyle = TextStyle(
            fontFamily = DMSansFontFamily,
            fontSize = 16.sp,
            color = extendedColors.hintTextColor,
        )
        return this
    }
}

val LocalAppTypography = staticCompositionLocalOf { AppTypography() }