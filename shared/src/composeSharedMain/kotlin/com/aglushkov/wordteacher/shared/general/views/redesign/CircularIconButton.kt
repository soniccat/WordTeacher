package com.aglushkov.wordteacher.shared.general.views.redesign

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.Icon
import androidx.compose.material.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.aglushkov.wordteacher.shared.compose.LocalExtendedColors
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource

@Composable
internal fun CircularIconButton(
    icon: DrawableResource,
    contentDescription: String,
    modifier: Modifier,
    contentPadding: PaddingValues,
    onClick: () -> Unit,
) {
    val colors = LocalExtendedColors.current
    IconButton(onClick = onClick, modifier = modifier) {
        Icon(
            painter = painterResource(icon),
            contentDescription = contentDescription,
            modifier = Modifier
                .background(colors.downloadButtonBg, CircleShape)
                .padding(contentPadding)
                .size(15.dp),
            tint = colors.downloadButtonIcon,
        )
    }
}
