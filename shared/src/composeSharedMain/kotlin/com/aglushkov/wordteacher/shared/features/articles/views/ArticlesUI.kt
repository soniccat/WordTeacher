package com.aglushkov.wordteacher.shared.features.articles.views

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import com.aglushkov.wordteacher.shared.features.articles.vm.ArticleViewItem
import com.aglushkov.wordteacher.shared.features.articles.vm.ArticlesVM
import com.aglushkov.wordteacher.shared.features.cardsets.vm.SectionPartType
import com.aglushkov.wordteacher.shared.features.dashboard.vm.HintViewItem
import com.aglushkov.wordteacher.shared.general.LocalDimens
import com.aglushkov.wordteacher.shared.general.LocalDimensWord
import com.aglushkov.wordteacher.shared.general.item.BaseViewItem
import com.aglushkov.wordteacher.shared.general.resources.resolve
import com.aglushkov.wordteacher.shared.general.views.CustomAnnotatedTextListItem
import com.aglushkov.wordteacher.shared.general.views.CustomTextListItemVerticalPaddings
import com.aglushkov.wordteacher.shared.general.views.DeletableCell
import com.aglushkov.wordteacher.shared.general.views.redesign.HintView
import com.aglushkov.wordteacher.shared.general.views.LoadingStatusView
import com.aglushkov.wordteacher.shared.general.views.redesign.SectionPart
import com.aglushkov.wordteacher.shared.general.views.windowInsetsHorizontalPadding
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import wordteacher.shared.generated.resources.Res
import wordteacher.shared.generated.resources.add_white_24
import wordteacher.shared.generated.resources.articles_no_articles
import wordteacher.shared.generated.resources.articles_title

@Composable
fun ArticlesUI(
    vm: ArticlesVM,
    modifier: Modifier = Modifier
) {
    val articles by vm.articles.collectAsState()
    var searchText by remember { mutableStateOf("") }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(color = MaterialTheme.colors.background),
    ) {
        Column{
//            CustomTopAppBar {
//                SearchView(Modifier, searchText, onTextChanged = { searchText = it }) {
//                    //vm.onWordSubmitted(searchText)
//                }
//            }
            TopAppBar(
                title = { Text(text = stringResource(Res.string.articles_title)) }
            )

            val data = articles.data()
            if (data?.isNotEmpty() == true) {
                LazyColumn(
                    modifier = Modifier.windowInsetsHorizontalPadding(),
                ) {
                    items(
                        data,
                        key = { it.id }
                    ) { item ->
                        ArticlesViewItem(item, vm)
                    }
                }
            } else {
                LoadingStatusView(
                    resource = articles,
                    loadingText = null,
                    errorText = vm.getErrorText(articles)?.resolve(),
                    emptyText = stringResource(Res.string.articles_no_articles)
                ) {
                    vm.onTryAgainClicked()
                }
            }
        }

        Box(
            modifier = Modifier.matchParentSize().windowInsetsHorizontalPadding(),
            contentAlignment = Alignment.BottomEnd
        ) {
            FloatingActionButton(
                onClick = { vm.onCreateTextArticleClicked() },
                modifier = Modifier.padding(
                    LocalDimensWord.current.articleHorizontalPadding
                )
            ) {
                Icon(
                    painter = painterResource(Res.drawable.add_white_24),
                    contentDescription = null
                )
            }
        }
    }
}

@Composable
private fun ArticlesViewItem(
    item: BaseViewItem<*>,
    vm: ArticlesVM
) = when (item) {
    is ArticleViewItem -> ArticleTitleView(
        item,
        onClick = { vm.onArticleClicked(item) },
        onDeleted = { vm.onArticleRemoved(item) }
    )
    is HintViewItem -> {
        HintView(
            hintType = item.firstItem(),
            contentPadding = PaddingValues(LocalDimens.current.contentPadding),
            onHidden = { vm.onHintClicked(item.firstItem()) }
        )
    }
    else -> {
        Text(
            text = "unknown item $item"
        )
    }
}

@Composable
fun ArticleTitleView(
    articleViewItem: ArticleViewItem,
    onClick: () -> Unit,
    onDeleted: () -> Unit
) {
    DeletableCell(
        Modifier,
        stateKey = articleViewItem.id,
        enabled = true,
        onClick,
        onDeleted
    ) {
        ArticleTitleView(articleViewItem)
    }
}

@Composable
fun ArticleTitleView(
    articleViewItem: ArticleViewItem,
    modifier: Modifier = Modifier,
    trailing: @Composable (BoxScope.() -> Unit)? = null,
    onClick: (() -> Unit)? = null,
    sectionPartType: SectionPartType = SectionPartType.SectionPartNone,
    withTopDivider: Boolean = false,
    withShadow: Boolean = false,
) {
    SectionPart(
        modifier.alpha(
            if (articleViewItem.isRead) 0.5f else 1.0f
        ),
        sectionPartType,
        onClick = onClick,
        withShadow = withShadow,
        withTopDivider = withTopDivider,
    ) {
        CustomAnnotatedTextListItem(
            title = articleViewItem.name,
            trailing = trailing,
            contentPadding = CustomTextListItemVerticalPaddings(),
        )
    }
}
