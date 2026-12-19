package com.aglushkov.wordteacher.shared.compose

import android.graphics.BlurMaskFilter
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.nativePaint

actual fun Paint.applyBlurMaskFilter(
    blurRadius: Float,
    shadowColor: Color
) {
    if (blurRadius > 0f) {
        isAntiAlias = true
        color = shadowColor
        nativePaint.maskFilter = BlurMaskFilter(
            blurRadius,
            BlurMaskFilter.Blur.NORMAL
        )
    } else {
        nativePaint.maskFilter = null
    }
}