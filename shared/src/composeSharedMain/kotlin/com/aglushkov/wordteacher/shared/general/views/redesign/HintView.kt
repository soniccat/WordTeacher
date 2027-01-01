package com.aglushkov.wordteacher.shared.general.views.redesign

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material.Icon
import androidx.compose.material.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.aglushkov.wordteacher.shared.compose.LocalExtendedColors
import com.aglushkov.wordteacher.shared.features.cardsets.vm.SectionPartType
import com.aglushkov.wordteacher.shared.general.LocalAppTypography
import com.aglushkov.wordteacher.shared.general.LocalDimens
import com.aglushkov.wordteacher.shared.general.settings.HintInlineContent
import com.aglushkov.wordteacher.shared.general.settings.HintType
import com.aglushkov.wordteacher.shared.general.settings.toAttributedString
import org.jetbrains.compose.resources.painterResource
import wordteacher.shared.generated.resources.Res
import wordteacher.shared.generated.resources.close_18

@Composable
fun HintView(
    modifier: Modifier = Modifier,
    hintType: HintType,
    topInnerPadding: Dp,
    sectionPartType: SectionPartType,
    isPrimary: Boolean = false,
    withShadow: Boolean = isPrimary,
    onHidden: () -> Unit = {},
) {
    SectionPart(
        modifier = modifier,
        sectionPartType = sectionPartType,
        isPrimary = isPrimary,
        withShadow = withShadow,
    ) {
        HintView(
            hintType = hintType,
            contentPadding = PaddingValues(
                top = topInnerPadding,
            ),
            isPrimary = isPrimary,
            onHidden = onHidden
        )
    }
}

@Composable
fun HintView(
    modifier: Modifier = Modifier,
    hintType: HintType,
    contentPadding: PaddingValues = PaddingValues(horizontal = LocalDimens.current.contentPadding),
    isPrimary: Boolean = false,
    onHidden: () -> Unit = {},
) {
    HintView(
        modifier,
        hintType,
        contentPadding,
        background = if (isPrimary) {
            LocalExtendedColors.current.hintBackgroundPrimary
        } else {
            LocalExtendedColors.current.hintBackground
        },
        border = if (isPrimary) {
            LocalExtendedColors.current.hintBorderPrimary
        } else {
            LocalExtendedColors.current.hintBorder
        },
        onHidden,
    )
}

@Composable
fun HintView(
    modifier: Modifier = Modifier,
    hintType: HintType,
    contentPadding: PaddingValues = PaddingValues(horizontal = LocalDimens.current.contentPadding),
    background: Color,
    border: Color,
    onHidden: () -> Unit = {},
) {
    var isVisible by remember { mutableStateOf(true) }
    AnimatedVisibility(
        visible = isVisible,
        enter = expandVertically(),
        exit = shrinkVertically()
    ) {
        DisposableEffect("Wait until hidden") {
            onDispose {
                if (!isVisible) {
                    onHidden()
                }
            }
        }

        Box(
            modifier = Modifier.fillMaxWidth()
                .padding(contentPadding)
                .then(modifier)
                .background(
                    color = background,
                    shape = RoundedCornerShape(LocalDimens.current.hintCornerRadius)
                )
                .border(
                    width = 1.dp,
                    color = border,
                    shape = RoundedCornerShape(size = LocalDimens.current.hintCornerRadius),
                )

        ) {
            Row(
                modifier = Modifier.fillMaxWidth()
            ) {
                BasicText(
                    text = hintType.toAttributedString(),
                    modifier = Modifier.weight(1.0f)
                        .padding(
                            start = 13.dp,
                            top = 11.dp,
                            bottom = 11.dp,
                        ),
                    style = LocalAppTypography.current.hintStyle,
                    inlineContent = HintInlineContent,
                )
                Icon(
                    painter = painterResource(Res.drawable.close_18),
                    contentDescription = null,
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable {
                            isVisible = false
                        }
                        .padding(4.dp),
                    tint = LocalExtendedColors.current.hintCloseColor //MaterialTheme.colors.onSurface.copy(alpha = 0.87f)
                )
            }
        }
    }
}
