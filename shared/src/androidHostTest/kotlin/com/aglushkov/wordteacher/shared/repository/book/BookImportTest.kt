package com.aglushkov.wordteacher.shared.repository.book

import com.aglushkov.wordteacher.shared.features.book.BookReaderIndex
import com.aglushkov.wordteacher.shared.features.book.BookChunkKey
import com.aglushkov.wordteacher.shared.features.articles.vm.ReadingListItem
import com.aglushkov.wordteacher.shared.features.articles.vm.mergeReadingList
import com.aglushkov.wordteacher.shared.general.TimeSourceImpl
import com.aglushkov.wordteacher.shared.general.resource.Resource
import com.aglushkov.wordteacher.shared.general.resource.isLoadedOrError
import com.aglushkov.wordteacher.shared.model.BookFormat
import com.aglushkov.wordteacher.shared.model.BookMetadata
import com.aglushkov.wordteacher.shared.model.BookNavigationKind
import com.aglushkov.wordteacher.shared.model.BookNavigationProvenance
import com.aglushkov.wordteacher.shared.model.BookReadingProgress
import com.aglushkov.wordteacher.shared.model.BookSourceKind
import com.aglushkov.wordteacher.shared.model.BookTarget
import com.aglushkov.wordteacher.shared.model.ShortArticle
import com.aglushkov.wordteacher.shared.repository.db.AppDatabase
import com.aglushkov.wordteacher.shared.repository.db.DatabaseDriverFactory
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.runBlocking
import okio.Buffer
import okio.FileSystem
import okio.Path.Companion.toOkioPath
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.net.InetSocketAddress
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26], manifest = Config.NONE)
class BookImportTest {
    @get:Rule val folder = TemporaryFolder()

    @Test
    fun importsEpub3AndPersistsNavigationAssetsAndProgress() = runBlocking {
        val (repositories, _) = setup()
        val importer = repositories.imports
        val repository = repositories.books
        val source = file(epub())
        val id = loaded(importer.import(source).last())
        val book = assertNotNull(repository.open(id))
        assertEquals("Fixture title", book.metadata.title)
        assertEquals(listOf("Fixture author"), book.metadata.authors)
        assertEquals(listOf(true, false), book.sections.map { it.isLinear }, book.sections.toString())
        val section = book.sections.first()
        val target = BookTarget("OPS/Text/chapter one.xhtml", "middle")
        val locator = assertNotNull(repository.resolve(id, target))
        assertTrue(locator.chunkIndex > 0)
        val readingOrder = BookReaderIndex(book.sections.filter { it.isLinear })
        val targetIndex = assertNotNull(readingOrder.indexOf(BookChunkKey(locator.sectionId, locator.chunkIndex)))
        assertEquals(locator.chunkIndex.toInt(), targetIndex)
        assertEquals(locator.sectionId, readingOrder.keyAt(targetIndex)?.sectionId)
        assertEquals(section.chunkCount.toInt(), readingOrder.size)
        assertNull(readingOrder.indexOf(BookChunkKey(book.sections.last().id, 0)))
        val chunk = repository.loadChunks(id, locator.sectionId, locator.chunkIndex, 1).single()
        assertTrue(chunk.text.substring(locator.utf16Offset).startsWith("😀Important note"))
        val note = chunk.style.spans.single { it.link != null }
        assertEquals("note", chunk.text.substring(note.start, note.end))
        assertNotNull(repository.resolve(id, assertNotNull(note.link?.target)))
        assertTrue(chunk.style.blocks.any { it.styles["color"] == "#123456" })
        assertTrue(chunk.style.spans.any { it.tag == "em" && chunk.text.substring(it.start, it.end) == "Important" })
        assertFalse(repository.loadChunks(id, section.id, 0, 4).any { it.text.contains("ignored script") })
        assertTrue(repository.loadChunks(id, section.id, 0, 4).all { it.text.length <= MAX_BOOK_CHUNK_LENGTH })

        val toc = book.navigation.filter { it.kind == BookNavigationKind.TOC }
        assertEquals("Group", toc[0].label)
        assertNull(toc[0].locator)
        assertEquals(toc[0].id, toc[1].parentId)
        assertEquals("Text/chapter%20one.xhtml#middle", toc[1].originalHref)
        assertEquals(locator, toc[1].locator)
        assertNull(toc[2].locator)
        assertEquals(locator, book.navigation.single { it.kind == BookNavigationKind.PAGE_LABEL }.locator)
        val css = assertNotNull(repository.asset(id, section.stylesheetAssetIds.single()))
        assertTrue(FileSystem.SYSTEM.exists(css.path))
        val cover = assertNotNull(repository.asset(id, assertNotNull(book.coverAssetId)))
        assertEquals("image/svg+xml", cover.mimeType)
        val original = assertNotNull(repository.originalFile(id))
        assertTrue(FileSystem.SYSTEM.exists(original))

        val progress = BookReadingProgress(locator, book.contentVersion, updatedAt = 123, sourceTarget = target)
        assertTrue(repository.saveProgress(id, progress))
        assertFalse(repository.saveProgress(id, progress.copy(locator = locator.copy(utf16Offset = locator.utf16Offset + 1))))
        assertFalse(repository.saveProgress(id, progress.copy(updatedAt = 122)))
        assertEquals(id, loaded(importer.import(source).last()))
        assertEquals(progress, repository.open(id)?.progress)
        repository.setComplete(id, true)
        val summary = loaded(repository.summaries.first { it.isLoadedOrError() }).single()
        assertTrue(summary.isComplete)
        assertEquals(123L, summary.lastReadAt)
        val ordered = mergeReadingList(listOf(
            ShortArticle(id, "Same ID and date", summary.addedAt, null, false),
            ShortArticle(id + 1, "Newer article", summary.addedAt + 1, null, false),
        ), listOf(summary))
        assertEquals(listOf("Newer article", "Same ID and date", summary.title), ordered.map {
            when (it) {
                is ReadingListItem.Article -> it.article.name
                is ReadingListItem.Book -> it.book.title
            }
        })
        assertEquals(listOf(id + 1, id, id), ordered.map { it.id })

        repository.delete(id)
        assertNull(repository.open(id))
        assertFalse(FileSystem.SYSTEM.exists(original))
        assertFalse(FileSystem.SYSTEM.exists(cover.path))
        assertTrue(loaded(repository.summaries.first { it.isLoadedOrError() }).isEmpty())
    }

    @Test
    fun importsEpub2FromARedirectWithGenericContentType() = runBlocking {
        val (repositories, _) = setup()
        val bytes = epub(epub2 = true)
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/redirect") { exchange ->
            exchange.responseHeaders.add("Location", "/download?id=1")
            exchange.sendResponseHeaders(302, -1)
            exchange.close()
        }
        server.createContext("/download") { exchange ->
            exchange.responseHeaders.add("Content-Type", "application/octet-stream")
            exchange.sendResponseHeaders(200, 0)
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()
        try {
            val url = "http://127.0.0.1:${server.address.port}/redirect"
            val id = loaded(repositories.imports.import(BookImportSource.Url(url)).last())
            val book = assertNotNull(repositories.books.open(id))
            assertEquals(BookSourceKind.URL, book.sourceKind)
            assertEquals(url, book.source)
            val item = book.navigation.single { it.kind == BookNavigationKind.TOC }
            assertEquals("NCX chapter", item.label)
            assertEquals(BookNavigationProvenance.AUTHORED, item.provenance)
            assertNotNull(item.locator)
            assertEquals(id, loaded(repositories.imports.import(file(bytes)).last()))
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun classifiesSharedPagesAndImportsAnExtensionlessEpubWithOneGet() = runBlocking<Unit> {
        val (repositories, _) = setup()
        val requests = AtomicInteger()
        val bytes = epub()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/landing") { exchange ->
            val html = """
                <!doctype html><html><body>
                    <a href="download?book=one" type="application/epub+zip">EPUB edition</a>
                    <a href="preview.pdf">PDF preview</a>
                    <a href="javascript:alert(1)" type="application/epub+zip">Invalid</a>
                </body></html>
            """.trimIndent().toByteArray()
            exchange.responseHeaders.add("Content-Type", "text/html")
            exchange.sendResponseHeaders(200, html.size.toLong())
            exchange.responseBody.use { it.write(html) }
        }
        server.createContext("/download") { exchange ->
            requests.incrementAndGet()
            exchange.responseHeaders.add("Content-Type", "application/octet-stream")
            exchange.sendResponseHeaders(200, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()
        try {
            val root = "http://127.0.0.1:${server.address.port}"
            val page = loaded(repositories.imports.importSharedUrl("$root/landing").last()) as BookUrlImportResult.WebPage
            assertEquals(listOf(BookDownloadLink("$root/download?book=one", "EPUB edition")), page.downloads)
            assertEquals(0, requests.get())
            val result = loaded(repositories.imports.importSharedUrl(page.downloads.single().url).last())
                as BookUrlImportResult.Imported
            assertEquals(1, requests.get())
            assertNotNull(repositories.books.open(result.bookId))
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun derivesHeadingsAndReconcilesUnfinishedImports() = runBlocking {
        val (repositories, database) = setup()
        database.awaitBooks()
        val root = folder.root.toOkioPath() / "books"
        val interrupted = "11111111-1111-1111-1111-111111111111"
        val orphan = "22222222-2222-2222-2222-222222222222"
        val pending = database.books.beginImport(BookMetadata("Pending"), BookFormat.EPUB,
            BookSourceKind.FILE, null, "pending", interrupted)
        FileSystem.SYSTEM.createDirectories(root / "library" / interrupted)
        FileSystem.SYSTEM.createDirectories(root / "staging" / orphan)
        assertNull(repositories.books.open(pending))
        repositories.imports.reconcile()
        assertTrue(database.books.pending().isEmpty())
        assertFalse(FileSystem.SYSTEM.exists(root / "library" / interrupted))
        assertFalse(FileSystem.SYSTEM.exists(root / "staging" / orphan))

        val id = loaded(repositories.imports.import(file(epub(withToc = false))).last())
        val outline = assertNotNull(repositories.books.open(id)).navigation
        assertEquals(listOf("Chapter heading"), outline.filter { it.provenance == BookNavigationProvenance.HEADING }.map { it.label })
        for ((bytes, reason) in listOf(
            epub(fixed = true) to BookImportException.Reason.FIXED_LAYOUT,
            epub(protected = true) to BookImportException.Reason.PROTECTED,
            "not a book".toByteArray() to BookImportException.Reason.UNSUPPORTED_FORMAT,
        )) {
            val error = repositories.imports.import(file(bytes)).last().throwable() as BookImportException
            assertEquals(reason, error.reason)
        }
    }

    private fun setup(): Pair<AndroidBookRepositories, AppDatabase> {
        val context = RuntimeEnvironment.getApplication()
        val time = TimeSourceImpl()
        val database = AppDatabase(DatabaseDriverFactory(context), time)
        return AndroidBookRepositories(database, FileSystem.SYSTEM, folder.root.toOkioPath(), time) to database
    }

    private fun file(bytes: ByteArray) = BookImportSource.File("mislabelled.bin") { Buffer().write(bytes) }

    private fun <T> loaded(result: Resource<T>): T {
        result.throwable()?.let { throw it }
        return assertNotNull(result.data())
    }

    private fun epub(
        epub2: Boolean = false, withToc: Boolean = true, fixed: Boolean = false, protected: Boolean = false,
    ): ByteArray {
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use { zip ->
            fun entry(path: String, content: String) {
                zip.putNextEntry(ZipEntry(path))
                zip.write(content.toByteArray())
                zip.closeEntry()
            }

            val navigation = if (epub2) {
                """<item id="ncx" href="toc.ncx" media-type="application/x-dtbncx+xml"/>"""
            } else if (withToc) {
                """<item id="nav" href="nav.xhtml" media-type="application/xhtml+xml" properties="nav"/>"""
            } else ""
            val coverProperty = if (epub2) "" else """properties="cover-image""""
            val version = if (epub2) "2.0" else "3.0"
            val toc = if (epub2) """toc="ncx"""" else ""

            entry("mimetype", "application/epub+zip")
            entry("META-INF/container.xml", """
                <container xmlns="urn:oasis:names:tc:opendocument:xmlns:container" version="1.0">
                  <rootfiles><rootfile full-path="OPS/book.opf" media-type="application/oebps-package+xml"/></rootfiles>
                </container>
            """.trimIndent())
            if (protected) entry("META-INF/rights.xml", "<rights/>")
            entry("OPS/book.opf", """
                <package xmlns="http://www.idpf.org/2007/opf" version="$version" unique-identifier="id">
                  <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                    <dc:identifier id="id">urn:fixture</dc:identifier>
                    <dc:title>Fixture title</dc:title>
                    <dc:creator>Fixture author</dc:creator>
                    <dc:language>en</dc:language>
                    ${if (fixed) "<meta property=\"rendition:layout\">pre-paginated</meta>" else ""}
                  </metadata>
                  <manifest>
                    $navigation
                    <item id="chapter" href="Text/chapter%20one.xhtml" media-type="application/xhtml+xml"/>
                    <item id="notes" href="Text/notes.xhtml" media-type="application/xhtml+xml"/>
                    <item id="css" href="book.css" media-type="text/css"/>
                    <item id="cover" href="cover.svg" media-type="image/svg+xml" $coverProperty/>
                  </manifest>
                  <spine $toc><itemref idref="chapter"/><itemref idref="notes" linear="no"/></spine>
                </package>
            """.trimIndent())
            entry("OPS/Text/chapter one.xhtml", """
                <html xmlns="http://www.w3.org/1999/xhtml" lang="en">
                <head><title>Chapter</title><link rel="stylesheet" href="../book.css"/></head>
                <body>
                  <h1>Chapter heading</h1>
                  <p class="styled">${"long paragraph ".repeat(660)}<span id="middle">😀<em>Important</em> <a href="notes.xhtml#n">note</a></span></p>
                  <script>ignored script</script>
                </body></html>
            """.trimIndent())
            entry("OPS/Text/notes.xhtml", """
                <html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops">
                <body><aside id="n" epub:type="footnote"><p>Note text</p><a href="chapter%20one.xhtml#middle">Back</a></aside></body></html>
            """.trimIndent())
            entry("OPS/book.css", "p.styled { color: #123456; }")
            entry("OPS/cover.svg", """<svg xmlns="http://www.w3.org/2000/svg" width="100" height="100"/>""")
            if (epub2) {
                entry("OPS/toc.ncx", """
                   <ncx xmlns="http://www.daisy.org/z3986/2005/ncx/" version="2005-1">
                   <navMap><navPoint id="chapter" playOrder="1"><navLabel><text>NCX chapter</text></navLabel>
                   <content src="Text/chapter%20one.xhtml#middle"/></navPoint></navMap></ncx>
                """.trimIndent())
            } else if (withToc) {
                entry("OPS/nav.xhtml", """
                    <html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops">
                    <body>
                      <nav epub:type="toc"><ol><li><span>Group</span><ol>
                        <li><a href="Text/chapter%20one.xhtml#middle">Middle</a></li>
                        <li><a href="Text/chapter%20one.xhtml#absent">Missing</a></li>
                      </ol></li></ol></nav>
                      <nav epub:type="page-list"><ol><li><a href="Text/chapter%20one.xhtml#middle">7</a></li></ol></nav>
                    </body></html>
                """.trimIndent())
            }
        }
        return bytes.toByteArray()
    }
}
