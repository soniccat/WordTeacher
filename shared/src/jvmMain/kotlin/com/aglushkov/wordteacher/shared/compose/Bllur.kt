package com.aglushkov.wordteacher.shared.compose

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import org.jetbrains.skia.FilterBlurMode
import org.jetbrains.skia.MaskFilter

actual fun Paint.applyBlurMaskFilter(
    blurRadius: Float,
    shadowColor: Color,
) {
    val skiaPaint = asFrameworkPaint()
    if (blurRadius > 0f) {
        color = shadowColor
        // Skia's sigma is roughly blurRadius / 2f to match Android's BlurMaskFilter radius
        skiaPaint.maskFilter = MaskFilter.makeBlur(FilterBlurMode.NORMAL, blurRadius / 2f)
    } else {
        skiaPaint.maskFilter = null
    }
}