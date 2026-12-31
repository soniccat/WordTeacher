package com.aglushkov.wordteacher.android_app.features.book

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.aglushkov.wordteacher.shared.general.resource.Resource
import com.aglushkov.wordteacher.shared.repository.book.BookDownloadLink
import com.aglushkov.wordteacher.shared.repository.book.BookImportException
import com.aglushkov.wordteacher.shared.repository.book.BookTextEncoding
import com.aglushkov.wordteacher.shared.repository.book.BookUrlImportResult
import org.jetbrains.compose.resources.stringResource
import wordteacher.shared.generated.resources.*

@Composable
internal fun BookImportDialog(
    state: Resource<BookUrlImportResult>,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
    onRetryWithEncoding: (BookTextEncoding) -> Unit,
) {
    if (state !is Resource.Loading && state !is Resource.Error) return
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(stringResource(Res.string.book_import)) },
        text = { BookImportStatus(state, onRetryWithEncoding) },
        confirmButton = {
            if (state is Resource.Error && state.canTryAgain) {
                TextButton(onClick = onRetry) { Text(stringResource(Res.string.library_retry)) }
            }
        },
        dismissButton = { TextButton(onClick = onCancel) { Text(stringResource(Res.string.book_cancel)) } },
    )
}

@Composable
internal fun SharedBookImportUI(
    state: Resource<BookUrlImportResult>,
    onAddArticle: () -> Unit,
    onRetry: () -> Unit,
    onRetryWithEncoding: (BookTextEncoding) -> Unit,
    onDownload: (BookDownloadLink) -> Unit,
    onImportHtml: () -> Unit,
    onCancel: () -> Unit,
) {
    val page = state.data() as? BookUrlImportResult.WebPage
    Scaffold(
        topBar = { TopAppBar(title = { Text(stringResource(Res.string.book_import)) }) },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (page != null) {
                if (page.downloads.isNotEmpty()) {
                    DownloadList(page.downloads, onDownload, Modifier.weight(1f, fill = false))
                }
                OutlinedButton(onClick = onImportHtml, modifier = Modifier.align(Alignment.End)) {
                    Text(stringResource(Res.string.book_import_html))
                }
            } else {
                BookImportStatus(state, onRetryWithEncoding, checking = state.progress() < 0.35f)
            }
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = onCancel) { Text(stringResource(Res.string.book_cancel)) }
                if (state is Resource.Error && state.canTryAgain) {
                    TextButton(onClick = onRetry) { Text(stringResource(Res.string.library_retry)) }
                }
                if (state is Resource.Error || page != null) {
                    Button(onClick = onAddArticle) { Text(stringResource(Res.string.library_add_article)) }
                }
            }
        }
    }
}

@Composable
private fun DownloadList(downloads: List<BookDownloadLink>, onDownload: (BookDownloadLink) -> Unit, modifier: Modifier) {
    LazyColumn(modifier.fillMaxWidth()) {
        item { Text(stringResource(Res.string.book_download_links), style = MaterialTheme.typography.subtitle1) }
        items(downloads, key = { it.url }) { link ->
            TextButton(onClick = { onDownload(link) }, Modifier.fillMaxWidth()) {
                Text(link.label, Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun BookImportStatus(
    state: Resource<BookUrlImportResult>,
    onRetryWithEncoding: (BookTextEncoding) -> Unit,
    checking: Boolean = false,
) {
    when (state) {
        is Resource.Loading -> Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(if (checking) Res.string.book_checking_link else Res.string.book_import_loading))
            if (state.progress >= 0f) LinearProgressIndicator(state.progress, Modifier.fillMaxWidth())
            else LinearProgressIndicator(Modifier.fillMaxWidth())
        }
        is Resource.Error -> when ((state.throwable as? BookImportException)?.reason) {
            BookImportException.Reason.TEXT_ENCODING -> Column {
                Text(stringResource(Res.string.book_import_encoding_error))
                for (encoding in BookTextEncoding.entries) {
                    val label = when (encoding) {
                        BookTextEncoding.WINDOWS_1251 -> Res.string.book_encoding_windows_1251
                        BookTextEncoding.WINDOWS_1252 -> Res.string.book_encoding_windows_1252
                    }
                    TextButton(onClick = { onRetryWithEncoding(encoding) }) { Text(stringResource(label)) }
                }
            }
            else -> Text(stringResource(bookImportErrorMessage(state.throwable as? BookImportException)))
        }
        else -> Unit
    }
}

private fun bookImportErrorMessage(error: BookImportException?) = when (error?.reason) {
    BookImportException.Reason.UNSUPPORTED_FORMAT -> Res.string.book_import_format_error
    BookImportException.Reason.FIXED_LAYOUT -> Res.string.book_import_layout_error
    BookImportException.Reason.PROTECTED -> Res.string.book_import_protection_error
    BookImportException.Reason.CORRUPT -> Res.string.book_import_corrupt_error
    BookImportException.Reason.TEXT_ENCODING -> Res.string.book_import_encoding_error
    BookImportException.Reason.LIMIT_EXCEEDED -> Res.string.book_import_limit_error
    BookImportException.Reason.NETWORK -> Res.string.book_import_network_error
    BookImportException.Reason.FILE_ACCESS -> Res.string.book_import_file_error
    null -> Res.string.error_default
}
