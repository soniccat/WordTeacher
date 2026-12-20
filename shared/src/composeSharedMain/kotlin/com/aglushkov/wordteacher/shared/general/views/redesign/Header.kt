package com.aglushkov.wordteacher.shared.general.views.redesign

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.aglushkov.wordteacher.shared.features.cardsets.vm.SectionPartType
import com.aglushkov.wordteacher.shared.general.LocalAppTypography
import com.aglushkov.wordteacher.shared.general.LocalDimens

@Composable
fun Header(
    text: String,
    sectionPartType: SectionPartType,
    isPrimary: Boolean = false,
    withShadow: Boolean = false,
) {
    SectionPart(
        Modifier.padding(top = 14.dp).fillMaxWidth(),
        sectionPartType,
        isPrimary = isPrimary,
        withShadow = withShadow,
    ) {
        Text(
            modifier = Modifier.padding(
                vertical = LocalDimens.current.halfOfContentPadding,
            ),
            text = text,
            style = LocalAppTypography.current.settingsTitle,
        )
    }
}