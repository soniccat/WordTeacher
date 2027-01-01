package com.aglushkov.wordteacher.shared.general.views.redesign

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.aglushkov.wordteacher.shared.compose.LocalExtendedColors
import com.aglushkov.wordteacher.shared.features.cardsets.vm.SectionPartType
import com.aglushkov.wordteacher.shared.general.LocalDimens

@Composable
fun SectionPart(
    modifier: Modifier = Modifier,
    sectionPartType: SectionPartType,
    onClick: (() -> Unit)? = null,
    padding: PaddingValues = PaddingValues(
        horizontal = LocalDimens.current.contentPadding
    ),
    inSectionPadding: PaddingValues = PaddingValues(
        horizontal = LocalDimens.current.sectionPadding
    ),
    isPrimary: Boolean = false,
    withShadow: Boolean = isPrimary,
    borderWidth: Dp = 1.dp,
    cornerRadius: Dp = 12.dp,
    withTopDivider: Boolean = false,
    dividerColor: Color = LocalExtendedColors.current.listDivider,
    content: @Composable BoxScope.() -> Unit
) {
    val borderColor = if (isPrimary) {
        LocalExtendedColors.current.sectionBorderPrimary
    } else {
        LocalExtendedColors.current.sectionBorder
    }
    SectionPart(
        modifier,
        sectionPartType,
        onClick,
        padding,
        inSectionPadding,
        background = if (isPrimary) {
            LocalExtendedColors.current.sectionBackgroundPrimary
        } else {
            LocalExtendedColors.current.sectionBackground
        },
        borderColor = borderColor,
        borderWidth = borderWidth,
        cornerRadius,
        dividerColor = if (withTopDivider) {
            dividerColor
        } else {
            null
        },
        shadowSize = if (withShadow) {
            7.dp
        } else {
            0.dp
        },
        content = content,
    )
}

@Composable
private fun SectionPart(
    modifier: Modifier = Modifier,
    sectionPartType: SectionPartType,
    onClick: (() -> Unit)? = null,
    padding: PaddingValues = PaddingValues(
        horizontal = LocalDimens.current.contentPadding
    ),
    inSectionPadding: PaddingValues = PaddingValues(
        horizontal = LocalDimens.current.sectionPadding
    ),
    background: Color = LocalExtendedColors.current.sectionBackground,
    borderColor: Color = LocalExtendedColors.current.sectionBorder,
    borderWidth: Dp = 1.dp,
    cornerRadius: Dp = 12.dp,
    dividerColor: Color? = null,
    dividerPadding: Dp = LocalDimens.current.halfOfContentPadding,
    shadowSize: Dp = 7.dp,
    content: @Composable BoxScope.() -> Unit
) {
    val shape = rememberSectionItemShape(sectionPartType, cornerRadius)
    Box(
        modifier.run {
            if (sectionPartType != SectionPartType.SectionPartNone) {
                padding(paddingValues = padding)
                .run {
                    if (sectionPartType == SectionPartType.SectionPartTop) {
                        topRoundedShadowAndBorder(
                            cornerRadius,
                            shadowSize = shadowSize,
                            borderColor = borderColor,
                            borderWidth = borderWidth,
                        )
                    } else if (sectionPartType == SectionPartType.SectionPartBottom) {
                        bottomRoundedShadowAndBorder(
                            cornerRadius,
                            shadowSize = shadowSize,
                            borderColor = borderColor,
                            borderWidth = borderWidth,
                            dividerColor = dividerColor,
                            dividerPadding = dividerPadding
                        )
                    } else if (sectionPartType == SectionPartType.SectionPartSingle) {
                        fullRoundedShadowAndBorder(
                            cornerRadius,
                            shadowSize = shadowSize,
                            borderColor = borderColor,
                            borderWidth = borderWidth,
                        )
                    } else {
                        horizontalShadowAndBorder(
                            shadowSize = shadowSize,
                            borderColor = borderColor,
                            borderWidth = borderWidth,
                            dividerColor = dividerColor,
                            dividerPadding = dividerPadding
                        )
                    }
                }
                .background(background, shape)
                .clip(shape)
                .run {
                    if (onClick != null) {
                        clickable(onClick = onClick)
                    } else {
                        this
                    }
                }
                .padding(paddingValues = inSectionPadding)
            } else {
                run {
                    if (onClick != null) {
                        clickable(onClick = onClick)
                    } else {
                        this
                    }
                }
                .padding(padding)
            }
        },
        content = content
    )
}

fun Modifier.topRoundedShadowAndBorder(
    cornerRadius: Dp,
    shadowSize: Dp = 7.dp,
    shadowOffsetY: Dp = 1.dp,
    shadowColor: Color = Color(0x1417393B),
    borderWidth: Dp = 1.dp,
    borderColor: Color = Color.LightGray,
    drawBottomBorder: Boolean = false
): Modifier = this.drawWithCache {
    val r = cornerRadius.toPx().coerceAtMost(minOf(size.width / 2f, size.height))
    val s = shadowSize.toPx()
    val offsetY = shadowOffsetY.toPx()
    val strokePx = borderWidth.toPx()
    val edgeColors = listOf(shadowColor, Color.Transparent)

    val shadowData = if (s > 0f) {
        val baseRadius = r + s
        val stopRatio = if (baseRadius > 0f) r / baseRadius else 0f
        val cornerStops = arrayOf(0f to shadowColor, stopRatio to shadowColor, 1f to Color.Transparent)
        val topReachValue = (s - offsetY).coerceAtLeast(0f)
        val sideTop = (r + offsetY).coerceAtMost(size.height)
        val sideHeight = (size.height - sideTop).coerceAtLeast(0f)

        object {
            val topReach = topReachValue
            val topBrush = if (topReachValue > 0f) {
                Brush.verticalGradient(
                    colors = edgeColors,
                    startY = 0f,
                    endY = -topReachValue
                )
            } else null
            val topSize = Size((size.width - 2 * r).coerceAtLeast(0f), topReachValue)

            val leftBrush = Brush.horizontalGradient(edgeColors, startX = 0f, endX = -s)
            val rightBrush = Brush.horizontalGradient(edgeColors, startX = size.width, endX = size.width + s)
            val sideStartY = sideTop
            val sideSize = Size(s, sideHeight)

            val topLeftBrush = Brush.radialGradient(
                colorStops = cornerStops,
                center = Offset(r, r + offsetY),
                radius = baseRadius
            )
            val topRightBrush = Brush.radialGradient(
                colorStops = cornerStops,
                center = Offset(size.width - r, r + offsetY),
                radius = baseRadius
            )
            val leftCornerTopLeft = Offset(-s, offsetY - s)
            val rightCornerTopLeft = Offset(size.width - r, offsetY - s)
            val cornerSize = Size(baseRadius, baseRadius)
        }
    } else null

    val borderStroke = if (strokePx > 0f) Stroke(width = strokePx) else null
    val borderPath = if (strokePx > 0f) {
        val half = strokePx / 2f
        val innerR = (r - half).coerceAtLeast(0f)
        Path().apply {
            if (drawBottomBorder) {
                addRoundRect(
                    RoundRect(
                        left = half,
                        top = half,
                        right = size.width - half,
                        bottom = size.height - half,
                        topLeftCornerRadius = CornerRadius(innerR),
                        topRightCornerRadius = CornerRadius(innerR),
                        bottomLeftCornerRadius = CornerRadius.Zero,
                        bottomRightCornerRadius = CornerRadius.Zero
                    )
                )
            } else {
                moveTo(half, size.height)
                lineTo(half, r)
                if (innerR > 0f) {
                    arcTo(
                        rect = Rect(half, half, 2 * r - half, 2 * r - half),
                        startAngleDegrees = 180f,
                        sweepAngleDegrees = 90f,
                        forceMoveTo = false
                    )
                } else {
                    lineTo(half, half)
                }
                lineTo(size.width - r, half)
                if (innerR > 0f) {
                    arcTo(
                        rect = Rect(size.width - 2 * r + half, half, size.width - half, 2 * r - half),
                        startAngleDegrees = 270f,
                        sweepAngleDegrees = 90f,
                        forceMoveTo = false
                    )
                } else {
                    lineTo(size.width - half, half)
                }
                lineTo(size.width - half, size.height)
            }
        }
    } else null

    onDrawWithContent {
        shadowData?.apply {
            if (topBrush != null) {
                drawRect(topBrush, Offset(r, -topReach), topSize)
            }
            drawRect(leftBrush, Offset(-s, sideStartY), sideSize)
            drawRect(rightBrush, Offset(size.width, sideStartY), sideSize)
            drawRect(topLeftBrush, leftCornerTopLeft, cornerSize)
            drawRect(topRightBrush, rightCornerTopLeft, cornerSize)
        }

        drawContent()

        if (borderPath != null && borderStroke != null) {
            drawPath(path = borderPath, color = borderColor, style = borderStroke)
        }
    }
}

fun Modifier.horizontalShadowAndBorder(
    shadowSize: Dp = 7.dp,
    shadowColor: Color = Color(0x1417393B),
    borderWidth: Dp = 1.dp,
    borderColor: Color = Color.LightGray,
    dividerColor: Color? = null,
    dividerPadding: Dp = 0.dp,
): Modifier = this.drawWithCache {
    val s = shadowSize.toPx()
    val strokePx = borderWidth.toPx()
    val edgeColors = listOf(shadowColor, Color.Transparent)

    // 1. Cache Left & Right Shadow Brushes
    val leftBrush = if (s > 0f) Brush.horizontalGradient(edgeColors, startX = 0f, endX = -s) else null
    val rightBrush = if (s > 0f) Brush.horizontalGradient(edgeColors, startX = size.width, endX = size.width + s) else null
    val sideSize = Size(s, size.height)

    // 2. Precompute inset X coordinates for crisp vertical borders
    val halfStroke = strokePx / 2f
    val leftBorderX = halfStroke
    val rightBorderX = size.width - halfStroke

    onDrawWithContent {
        // Step A: Draw left & right outer shadows behind background
        if (leftBrush != null && rightBrush != null) {
            drawRect(brush = leftBrush, topLeft = Offset(-s, 0f), size = sideSize)
            drawRect(brush = rightBrush, topLeft = Offset(size.width, 0f), size = sideSize)
        }

        // Step B: Draw background and composable content
        drawContent()

        // Step C: Draw left & right borders on top
        if (strokePx > 0f) {
            drawLine(
                color = borderColor,
                start = Offset(leftBorderX, 0f),
                end = Offset(leftBorderX, size.height),
                strokeWidth = strokePx
            )
            drawLine(
                color = borderColor,
                start = Offset(rightBorderX, 0f),
                end = Offset(rightBorderX, size.height),
                strokeWidth = strokePx
            )
        }

        dividerColor?.let {
            val strokeWidth = 1.dp.toPx()
            drawLine(
                color = it,
                start = Offset(dividerPadding.toPx(), strokeWidth / 2f),
                end = Offset(size.width - 2 * dividerPadding.toPx(), strokeWidth / 2f),
                strokeWidth = strokeWidth
            )
        }
    }
}

fun Modifier.bottomRoundedShadowAndBorder(
    cornerRadius: Dp,
    shadowSize: Dp = 7.dp,
    shadowOffsetY: Dp = 1.dp,
    shadowColor: Color = Color(0x1417393B),
    borderWidth: Dp = 1.dp,
    borderColor: Color = Color.LightGray,
    drawTopBorder: Boolean = false,
    dividerColor: Color? = null,
    dividerPadding: Dp = 0.dp,
): Modifier = this.drawWithCache {
    val r = cornerRadius.toPx().coerceAtMost(minOf(size.width / 2f, size.height))
    val s = shadowSize.toPx()
    val offsetY = shadowOffsetY.toPx()
    val strokePx = borderWidth.toPx()
    val edgeColors = listOf(shadowColor, Color.Transparent)

    val shadowData = if (s > 0f) {
        val baseRadius = r + s
        val stopRatio = if (baseRadius > 0f) r / baseRadius else 0f
        val cornerStops = arrayOf(0f to shadowColor, stopRatio to shadowColor, 1f to Color.Transparent)
        val sideHeight = (size.height - r + offsetY).coerceAtLeast(0f)
        val bottomReach = (s + offsetY).coerceAtLeast(0f)

        object {
            // Starts at `size.height` so there is no gap under the card, extending to `size.height + s + offsetY`
            val bottomBrush = if (bottomReach > 0f) {
                Brush.verticalGradient(
                    colors = edgeColors,
                    startY = size.height,
                    endY = size.height + bottomReach
                )
            } else null
            val bottomSize = Size((size.width - 2 * r).coerceAtLeast(0f), bottomReach)

            // Extended downward by `offsetY` to meet the shifted radial centers cleanly
            val leftBrush = Brush.horizontalGradient(edgeColors, startX = 0f, endX = -s)
            val rightBrush = Brush.horizontalGradient(edgeColors, startX = size.width, endX = size.width + s)
            val sideSize = Size(s, sideHeight)

            // Circular radials with radius `r + s` shifted down by `offsetY`
            val bottomLeftBrush = Brush.radialGradient(
                colorStops = cornerStops,
                center = Offset(r, size.height - r + offsetY),
                radius = baseRadius
            )
            val bottomRightBrush = Brush.radialGradient(
                colorStops = cornerStops,
                center = Offset(size.width - r, size.height - r + offsetY),
                radius = baseRadius
            )
            val leftCornerTopLeft = Offset(-s, size.height - r + offsetY)
            val rightCornerTopLeft = Offset(size.width - r, size.height - r + offsetY)
            val cornerSize = Size(baseRadius, baseRadius)
        }
    } else null

    val borderStroke = if (strokePx > 0f) Stroke(width = strokePx) else null
    val borderPath = if (strokePx > 0f) {
        val half = strokePx / 2f
        val innerR = (r - half).coerceAtLeast(0f)
        Path().apply {
            if (drawTopBorder) {
                addRoundRect(
                    RoundRect(
                        left = half,
                        top = half,
                        right = size.width - half,
                        bottom = size.height - half,
                        topLeftCornerRadius = CornerRadius.Zero,
                        topRightCornerRadius = CornerRadius.Zero,
                        bottomLeftCornerRadius = CornerRadius(innerR),
                        bottomRightCornerRadius = CornerRadius(innerR)
                    )
                )
            } else {
                moveTo(half, 0f)
                lineTo(half, size.height - r)
                if (innerR > 0f) {
                    arcTo(
                        rect = Rect(half, size.height - 2 * r + half, 2 * r - half, size.height - half),
                        startAngleDegrees = 180f,
                        sweepAngleDegrees = -90f,
                        forceMoveTo = false
                    )
                } else {
                    lineTo(half, size.height - half)
                }
                lineTo(size.width - r, size.height - half)
                if (innerR > 0f) {
                    arcTo(
                        rect = Rect(size.width - 2 * r + half, size.height - 2 * r + half, size.width - half, size.height - half),
                        startAngleDegrees = 90f,
                        sweepAngleDegrees = -90f,
                        forceMoveTo = false
                    )
                } else {
                    lineTo(size.width - half, size.height - half)
                }
                lineTo(size.width - half, 0f)
            }
        }
    } else null

    onDrawWithContent {
        shadowData?.apply {
            if (bottomBrush != null) {
                drawRect(bottomBrush, Offset(r, size.height), bottomSize)
            }
            drawRect(leftBrush, Offset(-s, 0f), sideSize)
            drawRect(rightBrush, Offset(size.width, 0f), sideSize)
            drawRect(bottomLeftBrush, leftCornerTopLeft, cornerSize)
            drawRect(bottomRightBrush, rightCornerTopLeft, cornerSize)
        }

        drawContent()

        if (borderPath != null && borderStroke != null) {
            drawPath(path = borderPath, color = borderColor, style = borderStroke)
        }

        dividerColor?.let {
            val strokeWidth = 1.dp.toPx()
            drawLine(
                color = it,
                start = Offset(dividerPadding.toPx(), strokeWidth / 2f),
                end = Offset(size.width - 2 * dividerPadding.toPx(), strokeWidth / 2f),
                strokeWidth = strokeWidth
            )
        }
    }
}

fun rememberSectionItemShape(
    sectionType: SectionPartType,
    cornerRadius: Dp = 6.dp
): Shape {
    return when(sectionType) {
        SectionPartType.SectionPartTop -> RoundedCornerShape(topStart = cornerRadius, topEnd = cornerRadius)
        SectionPartType.SectionPartBottom -> RoundedCornerShape(bottomStart = cornerRadius, bottomEnd = cornerRadius)
        SectionPartType.SectionPartSingle -> RoundedCornerShape(cornerRadius)
        else -> RectangleShape
    }
}

fun Modifier.fullRoundedShadowAndBorder(
    cornerRadius: Dp,
    shadowSize: Dp = 7.dp,
    shadowOffsetY: Dp = 1.dp,
    shadowColor: Color = Color(0x1417393B),
    borderWidth: Dp = 1.dp,
    borderColor: Color = Color.LightGray
): Modifier = this.drawWithCache {
    val r = cornerRadius.toPx().coerceAtMost(minOf(size.width / 2f, size.height / 2f))
    val s = shadowSize.toPx()
    val offsetY = shadowOffsetY.toPx()
    val strokePx = borderWidth.toPx()
    val edgeColors = listOf(shadowColor, Color.Transparent)

    val shadowData = if (s > 0f) {
        val baseRadius = r + s
        val stopRatio = if (baseRadius > 0f) r / baseRadius else 0f
        val cornerStops = arrayOf(0f to shadowColor, stopRatio to shadowColor, 1f to Color.Transparent)

        val topReachValue = (s - offsetY).coerceAtLeast(0f)
        val bottomReachValue = (s + offsetY).coerceAtLeast(0f)

        val topCenterY = r + offsetY
        val bottomCenterY = size.height - r + offsetY
        val sideStartY = topCenterY
        val sideHeight = (bottomCenterY - topCenterY).coerceAtLeast(0f)

        object {
            val topReach = topReachValue
            val topBrush = if (topReachValue > 0f) {
                Brush.verticalGradient(
                    colors = edgeColors,
                    startY = 0f,
                    endY = -topReachValue
                )
            } else null
            val topSize = Size((size.width - 2 * r).coerceAtLeast(0f), topReachValue)

            val bottomBrush = if (bottomReachValue > 0f) {
                Brush.verticalGradient(
                    colors = edgeColors,
                    startY = size.height,
                    endY = size.height + bottomReachValue
                )
            } else null
            val bottomSize = Size((size.width - 2 * r).coerceAtLeast(0f), bottomReachValue)

            val leftBrush = Brush.horizontalGradient(edgeColors, startX = 0f, endX = -s)
            val rightBrush = Brush.horizontalGradient(edgeColors, startX = size.width, endX = size.width + s)
            val sideTopY = sideStartY
            val sideSize = Size(s, sideHeight)

            val topLeftBrush = Brush.radialGradient(
                colorStops = cornerStops,
                center = Offset(r, topCenterY),
                radius = baseRadius
            )
            val topRightBrush = Brush.radialGradient(
                colorStops = cornerStops,
                center = Offset(size.width - r, topCenterY),
                radius = baseRadius
            )
            val bottomLeftBrush = Brush.radialGradient(
                colorStops = cornerStops,
                center = Offset(r, bottomCenterY),
                radius = baseRadius
            )
            val bottomRightBrush = Brush.radialGradient(
                colorStops = cornerStops,
                center = Offset(size.width - r, bottomCenterY),
                radius = baseRadius
            )

            val topLeftPos = Offset(-s, offsetY - s)
            val topRightPos = Offset(size.width - r, offsetY - s)
            val bottomLeftPos = Offset(-s, bottomCenterY)
            val bottomRightPos = Offset(size.width - r, bottomCenterY)
            val cornerSize = Size(baseRadius, baseRadius)
        }
    } else null

    val borderStroke = if (strokePx > 0f) Stroke(width = strokePx) else null
    val halfStroke = strokePx / 2f
    val innerR = (r - halfStroke).coerceAtLeast(0f)
    val borderTopLeft = Offset(halfStroke, halfStroke)
    val borderSize = Size((size.width - strokePx).coerceAtLeast(0f), (size.height - strokePx).coerceAtLeast(0f))
    val borderCornerRadius = CornerRadius(innerR)

    onDrawWithContent {
        shadowData?.apply {
            if (topBrush != null) {
                drawRect(topBrush, Offset(r, -topReach), topSize)
            }
            if (bottomBrush != null) {
                drawRect(bottomBrush, Offset(r, size.height), bottomSize)
            }
            if (sideSize.height > 0f) {
                drawRect(leftBrush, Offset(-s, sideTopY), sideSize)
                drawRect(rightBrush, Offset(size.width, sideTopY), sideSize)
            }
            drawRect(topLeftBrush, topLeftPos, cornerSize)
            drawRect(topRightBrush, topRightPos, cornerSize)
            drawRect(bottomLeftBrush, bottomLeftPos, cornerSize)
            drawRect(bottomRightBrush, bottomRightPos, cornerSize)
        }

        drawContent()

        if (borderStroke != null) {
            drawRoundRect(
                color = borderColor,
                topLeft = borderTopLeft,
                size = borderSize,
                cornerRadius = borderCornerRadius,
                style = borderStroke
            )
        }
    }
}

fun Modifier.borderWithoutHorizontal(
    strokeWidth: Dp,
    color: Color
): Modifier = this.drawBehind {
    val strokePx = strokeWidth.toPx()
    val halfStroke = strokePx / 2f

    // Left vertical border
    drawLine(
        color = color,
        start = Offset(halfStroke, 0f),
        end = Offset(halfStroke, size.height),
        strokeWidth = strokePx
    )

    // Right vertical border
    drawLine(
        color = color,
        start = Offset(size.width - halfStroke, 0f),
        end = Offset(size.width - halfStroke, size.height),
        strokeWidth = strokePx
    )
}

fun Modifier.bottomRoundedBorder(
    strokeWidth: Dp,
    color: Color,
    bottomCornerRadius: Dp,
): Modifier = this.drawBehind {
    val strokePx = strokeWidth.toPx()
    val halfStroke = strokePx / 2f
    val radiusPx = bottomCornerRadius.toPx()
    val diameter = radiusPx * 2f

    val path = Path().apply {
        // Top-left down to start of bottom-left curve
        moveTo(halfStroke, 0f)
        lineTo(halfStroke, size.height - radiusPx)

        // Bottom-left arc
        arcTo(
            rect = Rect(
                left = halfStroke,
                top = size.height - diameter + halfStroke,
                right = diameter - halfStroke,
                bottom = size.height - halfStroke
            ),
            startAngleDegrees = 180f,
            sweepAngleDegrees = -90f,
            forceMoveTo = false
        )

        // Bottom line to start of bottom-right curve
        lineTo(size.width - radiusPx, size.height - halfStroke)

        // Bottom-right arc
        arcTo(
            rect = Rect(
                left = size.width - diameter + halfStroke,
                top = size.height - diameter + halfStroke,
                right = size.width - halfStroke,
                bottom = size.height - halfStroke
            ),
            startAngleDegrees = 90f,
            sweepAngleDegrees = -90f,
            forceMoveTo = false
        )

        // Up to top-right
        lineTo(size.width - halfStroke, 0f)
    }

    drawPath(
        path = path,
        color = color,
        style = Stroke(width = strokePx)
    )
}

private fun topRoundedPath(
    size: Size,
    strokePx: Float,
    radiusPx: Float,
): Path {
    val halfStroke = strokePx / 2f
    val diameter = radiusPx * 2f

    return Path().apply {
        // Start at bottom-left, go up to start of top-left curve
        moveTo(halfStroke, size.height)
        lineTo(halfStroke, radiusPx)

        // Top-left arc
        arcTo(
            rect = Rect(
                left = halfStroke,
                top = halfStroke,
                right = diameter - halfStroke,
                bottom = diameter - halfStroke
            ),
            startAngleDegrees = 180f,
            sweepAngleDegrees = 90f,
            forceMoveTo = false
        )

        // Top line across to start of top-right curve
        lineTo(size.width - radiusPx, halfStroke)

        // Top-right arc
        arcTo(
            rect = Rect(
                left = size.width - diameter + halfStroke,
                top = halfStroke,
                right = size.width - halfStroke,
                bottom = diameter - halfStroke
            ),
            startAngleDegrees = 270f,
            sweepAngleDegrees = 90f,
            forceMoveTo = false
        )

        // Line down to bottom-right
        lineTo(size.width - halfStroke, size.height)
    }
}
