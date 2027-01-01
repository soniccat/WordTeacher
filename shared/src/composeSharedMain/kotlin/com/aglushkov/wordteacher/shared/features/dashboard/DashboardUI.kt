@file:OptIn(ExperimentalMaterialApi::class, ExperimentalMaterialApi::class, ExperimentalMaterialApi::class
)

package com.aglushkov.wordteacher.shared.features.dashboard

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.Button
import androidx.compose.material.ButtonDefaults
import androidx.compose.material.CircularProgressIndicator
import androidx.compose.material.ExperimentalMaterialApi
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.material.TopAppBar
import androidx.compose.material.contentColorFor
import androidx.compose.material.primarySurface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.unit.dp
import com.aglushkov.wordteacher.shared.general.views.redesign.Header
import com.aglushkov.wordteacher.shared.features.articles.views.ArticleTitleView
import com.aglushkov.wordteacher.shared.features.articles.vm.ArticleViewItem
import com.aglushkov.wordteacher.shared.features.cardsets.views.CardSetItemView
import com.aglushkov.wordteacher.shared.features.cardsets.views.CardSetSearchItemView
import com.aglushkov.wordteacher.shared.features.cardsets.vm.CardSetViewItem
import com.aglushkov.wordteacher.shared.features.cardsets.vm.RemoteCardSetViewItem
import com.aglushkov.wordteacher.shared.features.cardsets.vm.SectionPartType
import com.aglushkov.wordteacher.shared.features.dashboard.vm.DashboardCardSetTagsViewItem
import com.aglushkov.wordteacher.shared.features.dashboard.vm.DashboardCategoriesViewItem
import com.aglushkov.wordteacher.shared.features.dashboard.vm.DashboardExpandViewItem
import com.aglushkov.wordteacher.shared.features.dashboard.vm.DashboardHeadlineViewItem
import com.aglushkov.wordteacher.shared.features.dashboard.vm.DashboardOpenCardSetsItem
import com.aglushkov.wordteacher.shared.features.dashboard.vm.DashboardTryAgainViewItem
import com.aglushkov.wordteacher.shared.features.dashboard.vm.DashboardVM
import com.aglushkov.wordteacher.shared.features.dashboard.vm.HintViewItem
import com.aglushkov.wordteacher.shared.features.definitions.vm.WordLoadingViewItem
import com.aglushkov.wordteacher.shared.features.settings.vm.SettingsViewTitleItem
import com.aglushkov.wordteacher.shared.general.LocalAppTypography
import com.aglushkov.wordteacher.shared.general.LocalDimens
import com.aglushkov.wordteacher.shared.general.item.BaseViewItem
import com.aglushkov.wordteacher.shared.general.resource.StringResourceWrapper
import com.aglushkov.wordteacher.shared.general.resources.resolve
import com.aglushkov.wordteacher.shared.general.settings.HintType
import com.aglushkov.wordteacher.shared.general.toAnnotatedString
import com.aglushkov.wordteacher.shared.general.views.CustomAnnotatedTextListItem
import com.aglushkov.wordteacher.shared.general.views.CustomTextListItemVerticalPaddings
import com.aglushkov.wordteacher.shared.general.views.redesign.DownloadForOfflineButton
import com.aglushkov.wordteacher.shared.general.views.redesign.HintView
import com.aglushkov.wordteacher.shared.general.views.LoadingStatusView
import com.aglushkov.wordteacher.shared.general.views.redesign.BarDivider
import com.aglushkov.wordteacher.shared.general.views.redesign.CardSetProgress
import com.aglushkov.wordteacher.shared.general.views.redesign.ContinueReadingButton
import com.aglushkov.wordteacher.shared.general.views.redesign.FilterChip
import com.aglushkov.wordteacher.shared.general.views.redesign.MoreButton
import com.aglushkov.wordteacher.shared.general.views.redesign.SectionPart
import com.aglushkov.wordteacher.shared.general.views.windowInsetsHorizontalPadding
import org.jetbrains.compose.resources.stringResource
import wordteacher.shared.generated.resources.Res
import wordteacher.shared.generated.resources.dashboard_open_cardsets
import wordteacher.shared.generated.resources.dashboard_title
import wordteacher.shared.generated.resources.default_collapse
import wordteacher.shared.generated.resources.default_expand

@Composable
fun DashboardUI(
    vm: DashboardVM,
    modifier: Modifier = Modifier,
    fullyDrawnBlock: @Composable (()->Unit)? = null
) {
    val itemsState by vm.viewItems.collectAsState()
    val items = itemsState.data()

    fullyDrawnBlock?.invoke()
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(color = MaterialTheme.colors.background),
    ) {
        Column {
            TopAppBar(
                title = {
                    Text(
                        stringResource(Res.string.dashboard_title),
                        style = LocalAppTypography.current.topbarTitle
                    )
                },
            )
            BarDivider()

            if (items?.isNotEmpty() == true) {
                val headlineTagsState = rememberLazyListState()
                val cardSetTagsState = rememberLazyListState()

                LazyColumn(
                    modifier = Modifier.fillMaxWidth().windowInsetsHorizontalPadding(),
                    contentPadding = PaddingValues(
                        bottom = 100.dp
                    )
                ) {
                    items(
                        items = items,
                        key = { it.id },
                        contentType = { it.type }
                    ) { item ->
                        dashboardItem(
                            Modifier.animateItem(),
                            item,
                            vm,
                            headlineTagsState,
                            cardSetTagsState
                        )
                    }
                }
            } else {
                LoadingStatusView(
                    modifier = modifier,
                    resource = itemsState,
                    errorText = vm.getErrorText(itemsState)?.resolve()
                )
            }
        }
    }
}

@Composable
fun dashboardItem(
    modifier: Modifier,
    item: BaseViewItem<*>,
    vm: DashboardVM,
    headlineTagsState: LazyListState,
    cardSetTagsState: LazyListState,
) = when(item) {
    is CardSetViewItem -> CardSetItemView(
        item,
        onClick = {
            vm.onCardSetClicked(item)
        },
        isPremium = true,
        withTopDivider = item.withTopDivider,
        subtitlePrefix = { size: Int ->
            if (size > 0) {
                "$size words:"
            } else {
                ""
            }
        },
        trailing = {
            CardSetProgress(item.totalProgress) {
                vm.onCardSetStartLearningClicked(item)
            }
        }
    )
    is ArticleViewItem -> ArticleTitleView(
        item,
        sectionPartType = item.sectionPartType,
        trailing = {
            ContinueReadingButton {
                vm.onArticleClicked(item)
            }
        },
        onClick = {
            vm.onArticleClicked(item)
        },
        withTopDivider = item.withTopDivider,
        withShadow = item.withShadow,
    )
    is DashboardCategoriesViewItem -> {
        val horizontalPadding = LocalDimens.current.contentPadding
        LazyRow(
            state = headlineTagsState,
            contentPadding = PaddingValues(horizontal = horizontalPadding),
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            items(item.items.withIndex().toList(), key = { it.index }) {
                FilterChip(
                    text = it.value,
                    isSelected = item.selectedIndex == it.index,
                ) {
                    vm.onHeadlineCategoryChanged(it.index)
                }
            }
        }
    }
    is DashboardHeadlineViewItem -> {
        HeadlineUI(
            item,
            onClick = { vm.onHeadlineClicked(item) },
            onActionClick = { vm.onAddHeadlineClicked(item) },
            onLinkClick = { vm.onLinkClicked(it) }
        )
    }
    is DashboardExpandViewItem -> {
        MoreButton(
            modifier = Modifier.padding(
                horizontal = LocalDimens.current.contentPadding
            ),
            text = if (item.isExpanded) {
                stringResource(Res.string.default_collapse)
            } else {
                stringResource(Res.string.default_expand)
            },
        ) {
            vm.onExpandClicked(item)
        }
     }

    is DashboardOpenCardSetsItem -> {
        Button(
            onClick = {
                vm.onOpenCardSetsClicked(item.tagIndex, item.tagName)
            },
            modifier = Modifier.padding(
                horizontal = LocalDimens.current.contentPadding
            ).heightIn(min = 28.dp),
            contentPadding = PaddingValues(
                start = 8.dp,
                top = 4.dp,
                end = 8.dp,
                bottom = 4.dp
            ),
            colors = ButtonDefaults.buttonColors(
                backgroundColor = MaterialTheme.colors.primarySurface
            )
        ) {
            Text(
                StringResourceWrapper.String(Res.string.dashboard_open_cardsets).resolve(),
                color = contentColorFor(MaterialTheme.colors.primarySurface)
            )
        }
    }

    is DashboardTryAgainViewItem -> {
        Column(
            modifier = Modifier.padding(LocalDimens.current.contentPadding).fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(item.errorText.resolve(), style = LocalAppTypography.current.settingsText)
            Button(
                onClick = { vm.onDashboardTryAgainClicked() },
            ) {
                Text(text = item.tryAgainActionText.resolve())
            }
        }
    }

    is DashboardCardSetTagsViewItem -> {
        val horizontalPadding = LocalDimens.current.contentPadding
        LazyRow(
            state = cardSetTagsState,
            contentPadding = PaddingValues(horizontal = horizontalPadding),
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            items(item.items.withIndex().toList(), key = { it.index }) {
                val isSelected = item.selectedIndex == it.index
                FilterChip(
                    text = it.value,
                    isSelected = isSelected,
                ) {
                    vm.onCardSetTagChanged(it.index)
                }
            }
        }
    }

    is RemoteCardSetViewItem -> {
        CardSetSearchItemView(
            item,
            onClick = { vm.onRemoteCardSetClicked(item) },
        )
    }
    is SettingsViewTitleItem -> {
        Header(
            item.firstItem().resolve(),
            item.sectionPartType,
            item.isPrimary,
            withShadow = item.withShadow
        )
    }
    is WordLoadingViewItem -> {
        Box(Modifier.fillMaxWidth().padding(LocalDimens.current.contentPadding), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
    }
    is HintViewItem -> {
        HintView(
            hintType = item.firstItem(),
            topInnerPadding = LocalDimens.current.halfOfContentPadding,
            sectionPartType = item.sectionPartType,
            isPrimary = item.isPrimary,
            withShadow = item.firstItem() == HintType.DashboardUsersCardSets ||
                    item.firstItem() == HintType.DashboardUsersArticles,
            onHidden = { vm.onHintClicked(item.firstItem()) }
        )
    }
    else -> {
        Text(
            text = "unknown item $item",
            modifier = modifier
        )
    }
}

@Composable
private fun HeadlineUI(
    item: DashboardHeadlineViewItem,
    modifier: Modifier = Modifier,
    sectionPartType: SectionPartType = SectionPartType.SectionPartSingle,
    onClick: () -> Unit,
    onActionClick: () -> Unit,
    onLinkClick: (String) -> Unit,
) {
    SectionPart(
        modifier.alpha(
            if (item.isRead) 0.5f else 1.0f
        ).padding(bottom = 8.dp),
        sectionPartType,
        onClick = onClick,
    ) {
        CustomAnnotatedTextListItem(
            trailing = {
                DownloadForOfflineButton(onClick = onActionClick)
            },
            title = item.title,
            subtitle = item.description?.toAnnotatedString(
                linkColor = MaterialTheme.colors.secondary,
                onLinkClicked = onLinkClick
            ),
            contentPadding = CustomTextListItemVerticalPaddings(),
        )
    }
}