@file:OptIn(ExperimentalMaterialApi::class)

package com.aglushkov.wordteacher.shared.general.views.redesign

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.ChipDefaults
import androidx.compose.material.ExperimentalMaterialApi
import androidx.compose.material.FilterChip
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.aglushkov.wordteacher.shared.compose.LocalExtendedColors
import com.aglushkov.wordteacher.shared.general.LocalAppTypography

@Composable
fun FilterChip(
    text: String,
    isSelected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    FilterChip(
        onClick = onClick,
        modifier = modifier.defaultMinSize(100.dp),
        shape = RoundedCornerShape(18.dp),
        selected = isSelected,
        colors = ChipDefaults.filterChipColors(
            backgroundColor = if (isSelected) {
                LocalExtendedColors.current.chipSelectedBg
            } else {
                LocalExtendedColors.current.chipBg
            }
        )
    ) {
        Box(
            // Match the minWidth minus FilterChip's internal horizontal padding (~32.dp total)
            modifier = Modifier.defaultMinSize(minWidth = 68.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = text,
                color = if (isSelected) {
                    LocalExtendedColors.current.chipTextSelected
                } else {
                    LocalExtendedColors.current.chipText
                },
                textAlign = TextAlign.Center,
                style = LocalAppTypography.current.buttonTitle,
            )
        }
    }
}