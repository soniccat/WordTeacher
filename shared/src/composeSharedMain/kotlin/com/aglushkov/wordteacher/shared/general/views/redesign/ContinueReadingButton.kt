package com.aglushkov.wordteacher.shared.general.views.redesign

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.aglushkov.wordteacher.shared.compose.ComposeAppTheme
import org.jetbrains.compose.resources.stringResource
import wordteacher.shared.generated.resources.Res
import wordteacher.shared.generated.resources.arrow_forward_16
import wordteacher.shared.generated.resources.dashboard_reading_articles

@Composable
fun ContinueReadingButton(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(8.dp),
    onClick: () -> Unit,
) {
    CircularIconButton(
        icon = Res.drawable.arrow_forward_16,
        contentDescription = stringResource(Res.string.dashboard_reading_articles),
        modifier = modifier,
        contentPadding = contentPadding,
        onClick = onClick,
    )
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
