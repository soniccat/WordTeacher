package com.aglushkov.wordteacher.shared.general.views.redesign

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.aglushkov.wordteacher.shared.compose.LocalExtendedColors
import com.aglushkov.wordteacher.shared.general.views.StartLearningButton

@Composable
fun CardSetProgress(
    progress: Float,
    onClick: () -> Unit
) {
    val side = 40.dp
    Box(
        modifier = Modifier.size(side, side)
    ) {
        CircularProgressIndicator(
            progress = 1.0f,
            modifier = Modifier.padding(5.dp),
            color = LocalExtendedColors.current.cardSetProgressBg
        )
        CircularProgressIndicator(
            progress = progress,
            modifier = Modifier.padding(5.dp),
            color = LocalExtendedColors.current.cardSetProgressCurrent
        )
        StartLearningButton(
            modifier = Modifier.clickable(onClick = onClick)
        )
    }
}