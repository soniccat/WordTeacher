package com.aglushkov.wordteacher.shared.general.views.redesign

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.Icon
import androidx.compose.material.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.aglushkov.wordteacher.shared.compose.ComposeAppTheme
import com.aglushkov.wordteacher.shared.compose.LocalExtendedColors
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import wordteacher.shared.generated.resources.Res
import wordteacher.shared.generated.resources.arrow_forward_16
import wordteacher.shared.generated.resources.dashboard_reading_articles

@Composable
fun ContinueReadingButton(
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val colors = LocalExtendedColors.current
    IconButton(
        onClick = onClick,
        modifier = modifier
            .size(43.dp)
            .clip(CircleShape)
            .background(colors.downloadButtonBg),
    ) {
        Icon(
            painter = painterResource(Res.drawable.arrow_forward_16),
            contentDescription = stringResource(Res.string.dashboard_reading_articles),
            modifier = Modifier.size(19.dp),
            tint = colors.downloadButtonIcon,
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun ContinueReadingButtonPreview() {
    ComposeAppTheme {
        Box(Modifier.padding(16.dp)) {
            ContinueReadingButton(onClick = {})
        }
    }
}
