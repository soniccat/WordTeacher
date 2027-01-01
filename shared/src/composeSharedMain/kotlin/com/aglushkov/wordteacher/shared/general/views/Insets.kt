package com.aglushkov.wordteacher.shared.general.views

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

private val systemBarAndCutoutInsets: WindowInsets
    @Composable get() = WindowInsets.displayCutout.union(WindowInsets.systemBars)

@Composable
fun Modifier.windowInsetsHorizontalPadding() = windowInsetsPadding(
    systemBarAndCutoutInsets.only(WindowInsetsSides.Horizontal)
)

@Composable
fun windowInsetsLeft() = systemBarAndCutoutInsets.only(WindowInsetsSides.Left)

@Composable
fun Modifier.windowInsetsRightPadding() = windowInsetsPadding(
    systemBarAndCutoutInsets.only(WindowInsetsSides.Right)
)

@Composable
fun Modifier.windowInsetsVerticalPadding() = windowInsetsPadding(
    systemBarAndCutoutInsets.only(WindowInsetsSides.Vertical)
)

@Composable
fun Modifier.windowInsetsVerticalPaddingWithIME() = windowInsetsPadding(
    WindowInsets.safeDrawing
        .only(WindowInsetsSides.Vertical)
)
