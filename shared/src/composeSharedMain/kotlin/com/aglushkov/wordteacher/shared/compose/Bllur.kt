package com.aglushkov.wordteacher.shared.compose

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint

expect fun Paint.applyBlurMaskFilter(
    blurRadius: Float,
    shadowColor: Color = Color.Black.copy(alpha = 0.15f)
)