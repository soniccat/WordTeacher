package com.aglushkov.wordteacher.android_app.features.book

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.activity.viewModels
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.aglushkov.wordteacher.android_app.helper.resolveFileName
import com.aglushkov.wordteacher.shared.general.resource.RESOURCE_UNDEFINED_PROGRESS
import com.aglushkov.wordteacher.shared.general.resource.Resource
import com.aglushkov.wordteacher.shared.repository.book.BookDownloadLink
import com.aglushkov.wordteacher.shared.repository.book.BookImportException
import com.aglushkov.wordteacher.shared.repository.book.BookImportRepository
import com.aglushkov.wordteacher.shared.repository.book.BookImportSource
import com.aglushkov.wordteacher.shared.repository.book.BookTextEncoding
import com.aglushkov.wordteacher.shared.repository.book.BookUrlImportResult
import com.aglushkov.wordteacher.shared.repository.book.bookImportSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal fun ComponentActivity.bookImportViewModel(repository: () -> BookImportRepository): Lazy<BookImportViewModel> =
    viewModels {
        viewModelFactory {
            initializer { BookImportViewModel(createSavedStateHandle(), applicationContext, repository()) }
        }
    }

internal class BookImportViewModel(
    private val savedStateHandle: SavedStateHandle,
    private val context: Context,
    private val repository: BookImportRepository,
) : ViewModel() {
    private enum class Kind { FILE, SHARED_URL, DOWNLOAD }

    private val status = MutableStateFlow<Resource<BookUrlImportResult>>(Resource.Uninitialized())
    val state = status.asStateFlow()
    val showArticle = savedStateHandle.getStateFlow(SHOW_ARTICLE, false)
    private var job: Job? = null

    init {
        savedStateHandle.get<Long>(RESULT)?.let { status.value = Resource.Loaded(BookUrlImportResult.Imported(it)) }
            ?: retry()
    }

    fun pick(uri: Uri) {
        clear()
        val resolver = context.contentResolver
        try {
            if (resolver.persistedUriPermissions.none { it.uri == uri && it.isReadPermission }) {
                resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                savedStateHandle[OWNED_GRANT] = uri.toString()
            }
        } catch (_: SecurityException) {
            // The picker may provide only a temporary grant.
        }
        begin(Kind.FILE, uri.toString())
    }

    fun checkSharedUrl(url: String) {
        if (savedStateHandle.get<String>(SHARED_URL) == url) return
        clear()
        savedStateHandle[SHARED_URL] = url
        begin(Kind.SHARED_URL, url)
    }

    fun newShare() {
        clear()
        savedStateHandle.remove<String>(SHARED_URL)
        savedStateHandle[SHOW_ARTICLE] = false
    }

    fun addArticle() {
        clear()
        savedStateHandle[SHOW_ARTICLE] = true
    }

    fun importHtmlPage() {
        val page = status.value.data() as? BookUrlImportResult.WebPage ?: return
        val url = savedStateHandle.get<String>(SHARED_URL) ?: return
        savedStateHandle[STAGED_PAGE] = page.stagedId
        savedStateHandle.remove<String>(DOWNLOAD_NAME)
        savedStateHandle.remove<String>(DOWNLOAD_TYPE)
        begin(Kind.DOWNLOAD, url)
    }

    fun download(link: BookDownloadLink) {
        discardHtmlPage()
        savedStateHandle.remove<String>(STAGED_PAGE)
        savedStateHandle[DOWNLOAD_NAME] = link.suggestedName
        savedStateHandle[DOWNLOAD_TYPE] = link.suggestedContentType
        begin(Kind.DOWNLOAD, link.url)
    }

    private fun begin(kind: Kind, source: String) {
        savedStateHandle.remove<String>(ENCODING)
        savedStateHandle[KIND] = kind.name
        savedStateHandle[SOURCE] = source
        retry()
    }

    fun retryWithEncoding(encoding: BookTextEncoding) {
        savedStateHandle[ENCODING] = encoding.name
        retry()
    }

    fun retry() {
        val kind = savedStateHandle.get<String>(KIND)?.let(Kind::valueOf) ?: return
        val source = savedStateHandle.get<String>(SOURCE) ?: return
        val encoding = savedStateHandle.get<String>(ENCODING)?.let(BookTextEncoding::valueOf)
        job?.cancel()
        status.value = Resource.Loading(progress = RESOURCE_UNDEFINED_PROGRESS)
        job = viewModelScope.launch {
            try {
                val flow = when (kind) {
                    Kind.FILE -> {
                        val uri = Uri.parse(source)
                        val file = withContext(Dispatchers.IO) {
                            context.contentResolver.bookImportSource(uri, context.resolveFileName(uri))
                        }
                        repository.import(file, encoding)
                            .map { result -> result.map<BookUrlImportResult> { it?.let(BookUrlImportResult::Imported) } }
                    }
                    Kind.SHARED_URL -> repository.importSharedUrl(source, encoding)
                    Kind.DOWNLOAD -> {
                        val download = BookImportSource.Url(source, savedStateHandle[DOWNLOAD_NAME],
                            savedStateHandle[DOWNLOAD_TYPE], savedStateHandle[STAGED_PAGE])
                        repository.import(download, encoding)
                            .map { result -> result.map<BookUrlImportResult> { it?.let(BookUrlImportResult::Imported) } }
                    }
                }
                flow.collect { result ->
                    val imported = result.data() as? BookUrlImportResult.Imported
                    if (imported != null && result is Resource.Loaded) {
                        savedStateHandle[RESULT] = imported.bookId
                        savedStateHandle.remove<String>(KIND)
                        savedStateHandle.remove<String>(SOURCE)
                        releaseGrant()
                    }
                    status.value = result
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                val cause = if (kind == Kind.FILE) {
                    BookImportException(BookImportException.Reason.FILE_ACCESS, "Could not open the selected book", error)
                } else error
                status.value = Resource.Error(cause)
            }
        }
    }

    private fun discardHtmlPage() {
        val stagedId = (status.value.data() as? BookUrlImportResult.WebPage)?.stagedId
            ?: savedStateHandle.get<String>(STAGED_PAGE) ?: return
        viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) { repository.discardSharedPage(stagedId) }
    }

    fun clear() {
        job?.cancel()
        discardHtmlPage()
        job = null
        savedStateHandle.remove<String>(KIND)
        savedStateHandle.remove<String>(SOURCE)
        savedStateHandle.remove<Long>(RESULT)
        savedStateHandle.remove<String>(ENCODING)
        savedStateHandle.remove<String>(DOWNLOAD_NAME)
        savedStateHandle.remove<String>(DOWNLOAD_TYPE)
        savedStateHandle.remove<String>(STAGED_PAGE)
        releaseGrant()
        status.value = Resource.Uninitialized()
    }

    private fun releaseGrant() {
        val value = savedStateHandle.remove<String>(OWNED_GRANT) ?: return
        try {
            context.contentResolver.releasePersistableUriPermission(Uri.parse(value), Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (_: SecurityException) {
            // A provider can revoke a grant before the import finishes.
        }
    }

    override fun onCleared() {
        discardHtmlPage()
        releaseGrant()
    }

    private companion object {
        const val KIND = "epubImportKind"
        const val SOURCE = "epubImportSource"
        const val ENCODING = "bookImportEncoding"
        const val STAGED_PAGE = "bookStagedPage"
        const val DOWNLOAD_NAME = "bookDownloadName"
        const val DOWNLOAD_TYPE = "bookDownloadType"
        const val OWNED_GRANT = "epubImportGrant"
        const val RESULT = "epubImportResult"
        const val SHARED_URL = "epubSharedUrl"
        const val SHOW_ARTICLE = "epubSharedAsArticle"
    }
}
