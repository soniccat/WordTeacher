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
import androidx.compose.material.Icon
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
import com.aglushkov.wordteacher.shared.general.DMSansBoldFontFamily
import com.aglushkov.wordteacher.shared.general.primary21Light
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import wordteacher.shared.generated.resources.Res
import wordteacher.shared.generated.resources.arrow_forward_16
import wordteacher.shared.generated.resources.show_more

@Composable
fun MoreButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    text: String = stringResource(Res.string.show_more),
) {
    val shape = RoundedCornerShape(7.dp)

    Row(
        modifier = modifier
            .dropShadow(
                shape = shape,
                shadow = Shadow(
                    radius = 4.dp,
                    color = Color(0x2617393B),
                    offset = DpOffset(0.dp, 2.dp),
                ),
            )
            .clip(shape)
            .background(primary21Light)
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 44.dp)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = text,
            style = TextStyle(
                color = Color.White,
                fontFamily = DMSansBoldFontFamily(),
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp,
                lineHeight = 18.sp,
            ),
        )
        Icon(
            painter = painterResource(Res.drawable.arrow_forward_16),
            contentDescription = null,
            modifier = Modifier.size(16.dp),
            tint = Color.White,
        )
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
