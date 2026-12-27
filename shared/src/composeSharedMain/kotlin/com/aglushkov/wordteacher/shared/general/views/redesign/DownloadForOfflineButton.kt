package com.aglushkov.wordteacher.shared.general.views.redesign

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.aglushkov.wordteacher.shared.compose.ComposeAppTheme
import com.aglushkov.wordteacher.shared.compose.LocalExtendedColors
import org.jetbrains.compose.resources.painterResource
import wordteacher.shared.generated.resources.Res
import wordteacher.shared.generated.resources.download_for_offline

@Composable
fun DownloadForOfflineButton(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(12.dp),
) {
    val colors = LocalExtendedColors.current
    Icon(
        painter = painterResource(Res.drawable.download_for_offline),
        contentDescription = null,
        modifier = Modifier
            .clip(CircleShape)
            .then(modifier)
            .background(colors.downloadButtonBg)
            .padding(contentPadding)
            .size(19.dp),
        tint = colors.downloadButtonIcon,
    )
}

@Preview(showBackground = true)
@Composable
private fun MoreButtonPreview() {
    ComposeAppTheme {
        Box(Modifier.padding(16.dp)) {
            DownloadForOfflineButton()
        }
    }
}
