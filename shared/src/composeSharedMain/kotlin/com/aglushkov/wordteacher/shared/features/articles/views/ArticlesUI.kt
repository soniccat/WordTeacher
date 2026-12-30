package com.aglushkov.wordteacher.shared.features.articles.views

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.unit.dp
import com.aglushkov.wordteacher.shared.features.articles.vm.ArticleViewItem
import com.aglushkov.wordteacher.shared.features.articles.vm.ArticlesVM
import com.aglushkov.wordteacher.shared.features.articles.vm.BookViewItem
import com.aglushkov.wordteacher.shared.features.dashboard.vm.HintViewItem
import com.aglushkov.wordteacher.shared.general.LocalDimens
import com.aglushkov.wordteacher.shared.general.LocalDimensWord
import com.aglushkov.wordteacher.shared.general.item.BaseViewItem
import com.aglushkov.wordteacher.shared.general.resources.resolve
import com.aglushkov.wordteacher.shared.general.resource.Resource
import com.aglushkov.wordteacher.shared.model.BookSummary
import com.aglushkov.wordteacher.shared.general.views.CustomAnnotatedTextListItem
import com.aglushkov.wordteacher.shared.general.views.DeletableCell
import com.aglushkov.wordteacher.shared.general.views.HintView
import com.aglushkov.wordteacher.shared.general.views.LoadingStatusView
import com.aglushkov.wordteacher.shared.general.views.windowInsetsHorizontalPadding
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import wordteacher.shared.generated.resources.*

@Composable
fun ArticlesUI(
    vm: ArticlesVM,
    modifier: Modifier = Modifier,
    onImportBook: (() -> Unit)? = null,
    bookCover: @Composable (BookSummary) -> Unit = { BookCoverPlaceholder() },
) {
    val articles by vm.articles.collectAsState()
    var addMenu by remember { mutableStateOf(false) }
    val supportsBooks = onImportBook != null

    Box(modifier.fillMaxSize().background(MaterialTheme.colors.background)) {
        Column {
            TopAppBar(title = {
                Text(stringResource(if (supportsBooks) Res.string.library_title else Res.string.articles_title))
            })
            val data = articles.data().orEmpty()
            if (data.any { it !is HintViewItem } || (data.isNotEmpty() && articles is Resource.Loaded)) {
                if (articles is Resource.Error) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(vm.getErrorText(articles)?.resolve().orEmpty(), Modifier.weight(1f))
                        TextButton(onClick = vm::onTryAgainClicked) { Text(stringResource(Res.string.library_retry)) }
                    }
                }
                LazyColumn(
                    modifier = Modifier.fillMaxSize().windowInsetsHorizontalPadding(),
                    contentPadding = PaddingValues(bottom = 88.dp),
                ) {
                    items(data, key = { item ->
                        when (item) {
                            is ArticleViewItem -> "article:${item.articleId}"
                            is BookViewItem -> "book:${item.book.id}"
                            else -> "item:${item.id}"
                        }
                    }) { item ->
                        when (item) {
                            is ArticleViewItem -> ArticleTitleView(item, { vm.onArticleClicked(item) }, { vm.onArticleRemoved(item) })
                            is BookViewItem -> BookTitleView(item, { vm.onBookClicked(item) }, { vm.onBookRemoved(item) }, bookCover)
                            is HintViewItem -> HintView(hintType = item.firstItem(), contentPadding = PaddingValues(LocalDimens.current.contentPadding),
                                onHidden = { vm.onHintClicked(item.firstItem()) })
                        }
                    }
                }
            } else {
                LoadingStatusView(
                    resource = articles,
                    loadingText = null,
                    errorText = vm.getErrorText(articles)?.resolve(),
                    emptyText = stringResource(if (supportsBooks) Res.string.library_empty else Res.string.articles_no_articles),
                ) { vm.onTryAgainClicked() }
            }
        }

        Box(Modifier.align(Alignment.BottomEnd).windowInsetsHorizontalPadding()
            .padding(LocalDimensWord.current.articleHorizontalPadding)) {
            FloatingActionButton(onClick = {
                if (supportsBooks) addMenu = true else vm.onCreateTextArticleClicked()
            }) {
                Icon(painterResource(Res.drawable.add_white_24), stringResource(Res.string.library_add))
            }
            if (onImportBook != null) {
                DropdownMenu(expanded = addMenu, onDismissRequest = { addMenu = false }) {
                    DropdownMenuItem(onClick = { addMenu = false; vm.onCreateTextArticleClicked() }) {
                        Text(stringResource(Res.string.library_add_article))
                    }
                    DropdownMenuItem(onClick = { addMenu = false; onImportBook() }) {
                        Text(stringResource(Res.string.library_import_file))
                    }
                }
            }
        }
    }
}

@Composable
private fun BookTitleView(
    item: BookViewItem,
    onClick: () -> Unit,
    onDeleted: () -> Unit,
    bookCover: @Composable (BookSummary) -> Unit,
) {
    var confirmDelete by remember { mutableStateOf(false) }
    var actionsOpen by remember { mutableStateOf(false) }
    val book = item.book
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(start = 16.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(42.dp, 58.dp), contentAlignment = Alignment.Center) { bookCover(book) }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(book.title, style = MaterialTheme.typography.subtitle1)
            if (book.authors.isNotEmpty()) {
                Text(book.authors.joinToString(), style = MaterialTheme.typography.body2)
            }
            Text(
                stringResource(when {
                    book.isComplete -> Res.string.book_finished
                    book.lastReadAt != null -> Res.string.book_in_progress
                    else -> Res.string.book_unread
                }),
                style = MaterialTheme.typography.caption,
                color = MaterialTheme.colors.onSurface.copy(alpha = 0.65f),
            )
        }
        Box {
            IconButton(onClick = { actionsOpen = true }) {
                Icon(Icons.Default.MoreVert, stringResource(Res.string.book_actions))
            }
            DropdownMenu(actionsOpen, onDismissRequest = { actionsOpen = false }) {
                DropdownMenuItem(onClick = { actionsOpen = false; confirmDelete = true }) {
                    Text(stringResource(Res.string.book_delete))
                }
            }
        }
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(Res.string.book_delete)) },
            text = { Text(book.title) },
            confirmButton = {
                TextButton(onClick = { confirmDelete = false; onDeleted() }) {
                    Text(stringResource(Res.string.book_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text(stringResource(Res.string.book_cancel)) }
            },
        )
    }
}

@Composable
fun BookCoverPlaceholder() {
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colors.primary.copy(alpha = 0.12f),
        shape = MaterialTheme.shapes.small) {
        Box(contentAlignment = Alignment.Center) {
            Icon(Icons.Outlined.MenuBook, contentDescription = null, tint = MaterialTheme.colors.primary)
        }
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
        ArticleTitleView(Modifier, articleViewItem)
    }
}

@Composable
fun ArticleTitleView(
    modifier: Modifier,
    articleViewItem: ArticleViewItem
) {
    CustomAnnotatedTextListItem(
        modifier = modifier.alpha(
            if (articleViewItem.isRead) 0.5f else 1.0f
        ),
        title = articleViewItem.name,
    )
}
