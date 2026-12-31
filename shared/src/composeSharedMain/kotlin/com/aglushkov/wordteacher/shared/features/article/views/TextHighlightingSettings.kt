package com.aglushkov.wordteacher.shared.features.article.views

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.Checkbox
import androidx.compose.material.ExperimentalMaterialApi
import androidx.compose.material.ListItem
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import com.aglushkov.wordteacher.shared.features.article.vm.ArticleVM
import com.aglushkov.wordteacher.shared.general.LocalAppTypography
import com.aglushkov.wordteacher.shared.general.LocalDimens
import com.aglushkov.wordteacher.shared.general.resource.Resource
import com.aglushkov.wordteacher.shared.general.resource.hasData
import com.aglushkov.wordteacher.shared.general.resource.isLoading
import com.aglushkov.wordteacher.shared.general.resources.resolve
import com.aglushkov.wordteacher.shared.general.views.LoadingViewItemUI
import com.aglushkov.wordteacher.shared.general.views.windowInsetsRightPadding
import com.aglushkov.wordteacher.shared.model.WordTeacherWord
import com.aglushkov.wordteacher.shared.model.nlp.ChunkType
import com.aglushkov.wordteacher.shared.model.nlp.toStringResource
import com.aglushkov.wordteacher.shared.model.toStringResource
import org.jetbrains.compose.resources.stringResource
import wordteacher.shared.generated.resources.Res
import wordteacher.shared.generated.resources.article_side_sheet_part_of_speech_title
import wordteacher.shared.generated.resources.article_side_sheet_selection_cardset_words
import wordteacher.shared.generated.resources.article_side_sheet_selection_dicts
import wordteacher.shared.generated.resources.article_side_sheet_selection_filter_dict_single_word_entries
import wordteacher.shared.generated.resources.article_side_sheet_selection_phrases
import wordteacher.shared.generated.resources.article_side_sheet_title

@Composable
fun TextHighlightingSettings(
    selectionState: ArticleVM.SelectionState,
    dictPaths: Resource<List<String>>,
    onCardSetWordSelectionChanged: () -> Unit,
    onFilterDictSingleWordEntriesChanged: () -> Unit,
    onDictSelectionChanged: (String) -> Unit,
    onPhraseSelectionChanged: (ChunkType) -> Unit,
    onPartOfSpeechSelectionChanged: (WordTeacherWord.PartOfSpeech) -> Unit,
) {
    Text(
        modifier = Modifier.padding(all = LocalDimens.current.contentPadding).windowInsetsRightPadding(),
        text = stringResource(Res.string.article_side_sheet_title),
        style = LocalAppTypography.current.articleSideSheetSection
    )

    CheckableListItem(
        modifier = Modifier.windowInsetsRightPadding(),
        isChecked = selectionState.cardSetWords,
        text = stringResource(Res.string.article_side_sheet_selection_cardset_words),
        onClicked = onCardSetWordSelectionChanged
    )

    Text(
        modifier = Modifier.padding(all = LocalDimens.current.contentPadding).windowInsetsRightPadding(),
        text = stringResource(Res.string.article_side_sheet_selection_dicts),
        style = LocalAppTypography.current.articleSideSheetSection
    )
    val dictionaries = dictPaths.data().orEmpty()
    if (dictionaries.isNotEmpty()) {
        CheckableListItem(
            modifier = Modifier.windowInsetsRightPadding(),
            isChecked = selectionState.filterDictSingleWordEntries,
            text = stringResource(Res.string.article_side_sheet_selection_filter_dict_single_word_entries),
            onClicked = onFilterDictSingleWordEntriesChanged
        )
    }

    for (dictionary in dictionaries) {
        CheckableListItem(
            modifier = Modifier.windowInsetsRightPadding(),
            isChecked = dictionary !in selectionState.deselectedDicts,
            text = dictionary,
            onClicked = { onDictSelectionChanged(dictionary) }
        )
    }

    if (dictPaths.hasData() && dictPaths.isLoading()) {
        LoadingViewItemUI()
    }

    Text(
        modifier = Modifier.padding(all = LocalDimens.current.contentPadding).windowInsetsRightPadding(),
        text = stringResource(Res.string.article_side_sheet_selection_phrases),
        style = LocalAppTypography.current.articleSideSheetSection
    )
    for (chunkType in ChunkType.entries) {
        CheckableListItem(
            modifier = Modifier.windowInsetsRightPadding(),
            isChecked = selectionState.phrases.contains(chunkType),
            text = chunkType.toStringResource().resolve(),
            onClicked = { onPhraseSelectionChanged(chunkType) }
        )
    }

    Text(
        modifier = Modifier.padding(all = LocalDimens.current.contentPadding).windowInsetsRightPadding(),
        text = stringResource(Res.string.article_side_sheet_part_of_speech_title),
        style = LocalAppTypography.current.articleSideSheetSection
    )
    for (partOfSpeech in WordTeacherWord.PartOfSpeech.entries) {
        CheckableListItem(
            modifier = Modifier.windowInsetsRightPadding(),
            isChecked = selectionState.partsOfSpeech.contains(partOfSpeech),
            text = partOfSpeech.toStringResource().resolve(),
            onClicked = { onPartOfSpeechSelectionChanged(partOfSpeech) }
        )
    }
}

@OptIn(ExperimentalMaterialApi::class)
@Composable
fun CheckableListItem(
    modifier: Modifier = Modifier,
    isChecked: Boolean,
    text: String,
    onClicked: () -> Unit
) = ListItem(
    modifier = modifier.toggleable(value = isChecked, role = Role.Checkbox, onValueChange = { onClicked() }),
    trailing = {
        Checkbox(
            checked = isChecked,
            onCheckedChange = null
        )
    },
    text = { Text(text) },
)
