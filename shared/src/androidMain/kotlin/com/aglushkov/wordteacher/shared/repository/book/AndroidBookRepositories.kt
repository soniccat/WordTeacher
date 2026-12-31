package com.aglushkov.wordteacher.shared.repository.book

import android.content.ContentResolver
import android.net.Uri
import com.aglushkov.wordteacher.shared.general.TimeSource
import com.aglushkov.wordteacher.shared.model.BookFormat
import com.aglushkov.wordteacher.shared.repository.db.AppDatabase
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import okio.FileSystem
import okio.Path
import okio.source

class AndroidBookRepositories(database: AppDatabase, fileSystem: FileSystem, appFiles: Path, timeSource: TimeSource) {
    private val files = BookFileStore(fileSystem, appFiles / "books")
    val books = BookRepository(database, files)
    val imports = BookImportRepository(
        database, files, AndroidBookFormatDetector(),
        mapOf(
            BookFormat.EPUB to EpubBookParser(),
            BookFormat.FB2 to Fb2BookParser(),
            BookFormat.TXT to PlainTextBookParser(),
            BookFormat.MARKDOWN to MarkdownBookParser(),
            BookFormat.HTML to HtmlBookParser(),
        ),
        BookUrlLoader(HttpClient(OkHttp) {
            install(HttpTimeout) {
                connectTimeoutMillis = 15_000
                socketTimeoutMillis = 30_000
                requestTimeoutMillis = 300_000
            }
        }),
        timeSource,
        AndroidBookDownloadDiscovery(fileSystem),
    )
}

fun ContentResolver.bookImportSource(uri: Uri, displayName: String? = null): BookImportSource.File {
    require(uri.scheme == ContentResolver.SCHEME_CONTENT || uri.scheme == ContentResolver.SCHEME_FILE)
    val contentType = runCatching { getType(uri) }.getOrNull()
    return BookImportSource.File(displayName, contentType) {
        openInputStream(uri)?.source()
            ?: throw BookImportException(BookImportException.Reason.FILE_ACCESS, "Could not open the selected book")
    }
}
