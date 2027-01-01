package com.aglushkov.wordteacher.shared.general.views.redesign

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Button
import androidx.compose.material.ButtonDefaults
import androidx.compose.material.Icon
import androidx.compose.material.LocalContentColor
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aglushkov.wordteacher.shared.compose.ComposeAppTheme
import com.aglushkov.wordteacher.shared.compose.LightExtendedColors
import com.aglushkov.wordteacher.shared.compose.LocalExtendedColors
import com.aglushkov.wordteacher.shared.general.DMSansBoldFontFamily
import com.aglushkov.wordteacher.shared.general.LocalAppTypography
import com.aglushkov.wordteacher.shared.general.primary21Light
import com.aglushkov.wordteacher.shared.general.shapes
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import wordteacher.shared.generated.resources.Res
import wordteacher.shared.generated.resources.arrow_forward_16
import wordteacher.shared.generated.resources.show_more

@Composable
fun MoreButton(
    modifier: Modifier = Modifier,
    text: String = stringResource(Res.string.show_more),
    onClick: () -> Unit,
) {
    Button(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(7.dp),
        colors = ButtonDefaults.buttonColors(backgroundColor = LocalExtendedColors.current.buttonBg),
    ) {
        Text(
            text = text,
            color = LocalExtendedColors.current.buttonText,
            style = LocalAppTypography.current.buttonTitle,
        )
//        Icon(
//            painter = painterResource(Res.drawable.arrow_forward_16),
//            contentDescription = null,
//            modifier = Modifier.padding(start = 8.dp).size(16.dp),
//            tint = MaterialTheme.colors.background,
//        )
    }
}

@Preview(showBackground = true)
@Composable
private fun MoreButtonPreview() {
    ComposeAppTheme {
        Box(Modifier.padding(16.dp)) {
            MoreButton(onClick = {})
        }
    }
}
