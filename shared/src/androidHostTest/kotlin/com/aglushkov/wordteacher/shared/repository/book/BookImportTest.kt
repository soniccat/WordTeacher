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
import java.nio.charset.Charset
import java.util.Base64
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

    @Test
    fun importsPlainFb2WithNestedSectionsNotesStylesAndImages() = runBlocking {
        val (repositories, _) = setup()
        val longParagraph = "Sample 😀 sentence. ".repeat(6000).trimEnd()
        val svg = """<svg xmlns="http://www.w3.org/2000/svg" width="1" height="1"><rect width="1" height="1"/></svg>"""
        val binary = Base64.getEncoder().encodeToString(svg.toByteArray()).chunked(19).joinToString("\n            ")
        val bytes = """
            <?xml version="1.0" encoding="UTF-8"?>
            <FictionBook xmlns="$FB2_NAMESPACE" xmlns:lnk="$FB2_XLINK">
              <stylesheet type="text/css">style[name="accent"] { color: #123456 } section > subtitle { text-align: center }</stylesheet>
              <description>
                <title-info>
                  <author><first-name>Sample</first-name><last-name>Writer</last-name></author>
                  <author><nickname>Pen Name</nickname></author>
                  <book-title>FictionBook fixture</book-title>
                  <annotation><p>First line.</p><p>Second line.</p></annotation>
                  <coverpage><image lnk:href="#cover.svg"/></coverpage><lang>en</lang>
                </title-info>
                <document-info><id>fb2-fixture</id></document-info>
                <publish-info><publisher>Sample Press</publisher></publish-info>
              </description>
              <body>
                <title><p>Main book</p></title>
                <section id="chapter">
                  <title><p>Chapter <emphasis>one</emphasis></p></title>
                  <epigraph><p>Epigraph text.</p><text-author>Attribution</text-author></epigraph>
                  <p>$longParagraph</p>
                  <section>
                    <title><p>Nested section</p></title>
                    <subtitle>Subtitle</subtitle>
                    <p id="return"><style name="accent">Styled text</style> <a lnk:href="#n1" type="note">Note 1</a></p>
                    <empty-line/>
                    <poem><stanza><v><![CDATA[  ]]>Verse one</v><v>Verse two</v></stanza></poem>
                    <image lnk:href="#cover.svg" alt="Cover illustration"/>
                    <table><tr><th>Table heading</th><td align="right" colspan="2">Table value</td></tr></table>
                  </section>
                </section>
              </body>
              <body name="notes">
                <section id="n1"><title><p>Note heading</p></title><p>Note body <a lnk:href="#return">Back</a></p></section>
              </body>
              <binary id="cover.svg" content-type="image/svg+xml">$binary</binary>
            </FictionBook>
        """.trimIndent().toByteArray()

        val id = loaded(repositories.imports.import(file(bytes)).last())
        val repository = repositories.books
        val book = assertNotNull(repository.open(id))
        assertEquals(BookFormat.FB2, book.format)
        assertEquals(BookMetadata("FictionBook fixture", listOf("Sample Writer", "Pen Name"), "en",
            "Sample Press", "fb2-fixture", "First line. Second line."), book.metadata)
        assertEquals(listOf("Main book", "notes"), book.sections.map { it.label })
        assertEquals(listOf(true, false), book.sections.map { it.isLinear })
        val (main, notes) = book.sections
        val chunks = repository.loadChunks(id, main.id, 0, 32)
        assertTrue(chunks.size > 2)
        assertTrue(chunks.all { it.text.length <= MAX_BOOK_CHUNK_LENGTH })
        val firstContinuation = chunks.first { it.style.blocks.any { block -> block.continuesInNext } }
        val longBlock = firstContinuation.style.blocks.last()
        val restoredParagraph = chunks.flatMap { chunk ->
            chunk.style.blocks.filter { it.elementId == longBlock.elementId }
                .map { chunk.text.substring(it.start, it.end) }
        }.joinToString("")
        assertEquals(longParagraph, restoredParagraph)
        assertTrue(chunks.any { chunk -> chunk.style.blocks.any { it.tag == "v" && chunk.text.substring(it.start, it.end) == "  Verse one" } })
        assertTrue(chunks.any { chunk -> chunk.style.blocks.any { it.tag == "empty-line" } })
        assertTrue(chunks.any { chunk -> chunk.style.blocks.any { it.tag == "td" && it.styles["text-align"] == "right" } })

        val toc = book.navigation
        assertEquals(listOf("Chapter one", "Nested section"), toc.map { it.label })
        assertEquals(toc.first().id, toc.last().parentId)
        assertEquals("#chapter", toc.first().originalHref)
        assertTrue(assertNotNull(toc.last().locator).chunkIndex > 0)
        val returnPoint = assertNotNull(repository.resolve(id, BookTarget(FB2_RESOURCE, "return")))
        val chunk = chunks.single { it.index == returnPoint.chunkIndex }
        assertTrue(chunk.text.substring(returnPoint.utf16Offset).startsWith("Styled text Note 1"))
        assertTrue(chunk.style.spans.any { it.tag == "span" && it.styles["color"] == "#123456" })
        assertTrue(chunk.style.blocks.any { it.styles["text-align"] == "center" })
        val link = assertNotNull(chunk.style.spans.firstNotNullOfOrNull { it.link })
        val note = assertNotNull(repository.resolve(id, assertNotNull(link.target)))
        assertEquals(notes.id, note.sectionId)
        val noteChunk = repository.loadChunks(id, notes.id, note.chunkIndex, 1).single()
        assertTrue(noteChunk.text.substring(note.utf16Offset).startsWith("Note heading"))
        val backlink = assertNotNull(noteChunk.style.spans.firstNotNullOfOrNull { it.link?.target })
        assertEquals(returnPoint, repository.resolve(id, backlink))

        val cover = assertNotNull(repository.asset(id, assertNotNull(book.coverAssetId)))
        assertEquals("image/svg+xml", cover.mimeType)
        assertEquals(svg, FileSystem.SYSTEM.read(cover.path) { readUtf8() })
        assertTrue(chunks.any { item -> item.style.spans.any {
            it.tag == "img" && it.attributes["assetId"] == cover.id && it.attributes["alt"] == "Cover illustration"
        } })
        assertNotNull(repository.asset(id, main.stylesheetAssetIds.single()))
        val progress = BookReadingProgress(returnPoint, book.contentVersion, updatedAt = 123,
            sourceTarget = BookTarget(FB2_RESOURCE, "return"))
        assertTrue(repository.saveProgress(id, progress))
        assertEquals(id, loaded(repositories.imports.import(file(bytes)).last()))
        assertEquals(progress, repository.open(id)?.progress)
    }

    @Test
    fun discoversFb2DownloadsAndImportsAnExtensionlessZipWithLegacyEncoding() = runBlocking<Unit> {
        val (repositories, _) = setup()
        val fb2 = """
            <?xml version="1.0" encoding="windows-1251"?>
            <fb:FictionBook xmlns:fb="$FB2_NAMESPACE">
              <fb:description><fb:title-info><fb:book-title>Книга</fb:book-title></fb:title-info></fb:description>
              <fb:body><fb:section><fb:p>Текст книги.</fb:p></fb:section></fb:body>
            </fb:FictionBook>
        """.trimIndent().toByteArray(Charset.forName("windows-1251"))
        val bytes = zippedBook("books/Книга.FB2" to fb2, "README.txt" to "Fixture".toByteArray())
        val requests = AtomicInteger()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/landing") { exchange ->
            val html = """
                <!doctype html><html><body>
                    <a href="download?book=one" type="application/x-fictionbook+xml">FB2 edition</a>
                    <a href="archive.FB2.ZIP?mirror=1">ZIP edition</a>
                    <a href="unrelated.zip">Unrelated ZIP</a>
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
            assertEquals(listOf(BookDownloadLink("$root/download?book=one", "FB2 edition"),
                BookDownloadLink("$root/archive.FB2.ZIP?mirror=1", "ZIP edition")), page.downloads)
            val result = loaded(repositories.imports.importSharedUrl(page.downloads.first().url).last())
                as BookUrlImportResult.Imported
            assertEquals(1, requests.get())
            val book = assertNotNull(repositories.books.open(result.bookId))
            assertEquals(BookFormat.FB2, book.format)
            assertEquals(BookSourceKind.URL, book.sourceKind)
            assertEquals("Книга", book.metadata.title)
            val chunk = repositories.books.loadChunks(book.id, book.sections.single().id, 0, 1).single()
            assertEquals("Текст книги.", chunk.text)
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun streamsPlainTextWithBomParagraphsChapterNavigationAndPageBreaks() = runBlocking {
        val (repositories, _) = setup()
        val longLine = "x".repeat(MAX_BOOK_CHUNK_LENGTH - 1) + "😀" + "y".repeat(MAX_BOOK_CHUNK_LENGTH * 3)
        val text = "Chapter 1: Arrival\r\n\r\n\tIndented\r\nSecond line\r\n\u000cChapter 2\r\n$longLine"
        val bytes = byteArrayOf(0xff.toByte(), 0xfe.toByte()) + text.toByteArray(Charsets.UTF_16LE)
        val id = loaded(repositories.imports.import(file(bytes, "Notes.TXT")).last())
        val book = assertNotNull(repositories.books.open(id))
        assertEquals(BookFormat.TXT, book.format)
        assertEquals("Notes", book.metadata.title)
        assertEquals(listOf("Chapter 1: Arrival", "Chapter 2"), book.navigation.map { it.label })
        val section = book.sections.single()
        val chunks = repositories.books.loadChunks(id, section.id, 0, section.chunkCount.toInt())
        assertTrue(chunks.first().text.contains("\n\n\tIndented\nSecond line"))
        assertTrue(chunks.any { chunk -> chunk.style.blocks.any { it.attributes["pageBreak"] == "true" } })
        val chapter = assertNotNull(book.navigation.last().locator)
        assertTrue(chunks[chapter.chunkIndex.toInt()].text.substring(chapter.utf16Offset).startsWith("Chapter 2"))
        assertEquals(longLine, chunks.flatMap { chunk ->
            chunk.style.blocks.filter { it.continuedFromPrevious || it.continuesInNext }.map {
                chunk.text.substring(it.start, it.end)
            }
        }.joinToString(""))
        assertTrue(chunks.all {
            it.text.length <= MAX_BOOK_CHUNK_LENGTH && it.text.lastOrNull()?.isHighSurrogate() != true
        })
    }

    @Test
    fun retriesTextWithAnExplicitLegacyEncodingAndLeavesItsOutlineEmpty() = runBlocking {
        val (repositories, database) = setup()
        val source = file("Привет, мир!".toByteArray(Charset.forName("windows-1251")), "hello.txt")
        val rejected = repositories.imports.import(source).last() as Resource.Error
        assertEquals(BookImportException.Reason.TEXT_ENCODING, (rejected.throwable as BookImportException).reason)
        assertTrue(database.books.pending().isEmpty())
        val id = loaded(repositories.imports.import(source, BookTextEncoding.WINDOWS_1251).last())
        val book = assertNotNull(repositories.books.open(id))
        assertTrue(book.navigation.isEmpty())
        assertEquals("Привет, мир!", repositories.books.loadChunks(id, book.sections.single().id, 0, 1).single().text)
    }

    @Test
    fun mapsMarkdownStructureAndResolvesDuplicateHeadingSlugs() = runBlocking {
        val (repositories, _) = setup()
        val markdown = """
            # Start

            Jump to [second topic](#topic-1). [Unsafe](javascript:alert%281%29)

            ## Topic

            > A *quote* with **strong** and `inline code`.

            3. First item
            4. Second item

            ~~~kotlin
              val x = 1
            ~~~

            ---

            ## Topic

            ![A sketch](missing.png)

            <script>inert()</script>
        """.trimIndent()
        val bytes = markdown.encodeToByteArray()
        val id = loaded(repositories.imports.import(file(bytes, "Guide.MARKDOWN")).last())
        val book = assertNotNull(repositories.books.open(id))
        assertEquals(BookFormat.MARKDOWN, book.format)
        assertEquals(listOf("Start", "Topic", "Topic"), book.navigation.map { it.label })
        assertEquals(listOf(null, book.navigation.first().id, book.navigation.first().id), book.navigation.map { it.parentId })
        assertEquals(listOf("start", "topic", "topic-1"), book.navigation.map { it.target?.fragmentId })
        val section = book.sections.single()
        val chunks = repositories.books.loadChunks(id, section.id, 0, section.chunkCount.toInt())
        val links = chunks.flatMap { it.style.spans }.mapNotNull { it.link }
        assertEquals(book.navigation.last().locator, repositories.books.resolve(id, assertNotNull(links.single().target)))
        assertTrue(chunks.flatMap { it.style.spans }.map { it.tag }.containsAll(listOf("em", "strong", "code", "image-alt")))
        val blocks = chunks.flatMap { it.style.blocks }
        assertTrue(blocks.any { block -> block.ancestors.any { it.tag == "blockquote" } })
        assertEquals(listOf("3", "4"), blocks.mapNotNull { block ->
            block.ancestors.firstNotNullOfOrNull { it.attributes["listNumber"] }
        })
        assertTrue(blocks.any { it.tag == "pre" })
        assertTrue(blocks.any { it.tag == "hr" })
        assertTrue(chunks.any { it.text.contains("  val x = 1") })
        assertTrue(chunks.any { it.text.contains("A sketch") && it.text.contains("<script>inert()</script>") })
        val textId = loaded(repositories.imports.import(file(bytes, "Guide.txt")).last())
        assertTrue(textId != id)
        assertEquals(BookFormat.TXT, repositories.books.open(textId)?.format)
    }

    @Test
    fun discoversTextDownloadsAndUsesTheFinalResponseHints() = runBlocking<Unit> {
        val (repositories, _) = setup()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        fun page(path: String, type: String, bytes: ByteArray, disposition: String? = null) {
            server.createContext(path) { exchange ->
                exchange.responseHeaders.add("Content-Type", type)
                disposition?.let { exchange.responseHeaders.add("Content-Disposition", it) }
                exchange.sendResponseHeaders(200, bytes.size.toLong())
                exchange.responseBody.use { it.write(bytes) }
            }
        }
        page("/landing.md", "text/plain", """
            <!doctype html><html><body>
                <a href="/fetch" download="guide.md">Markdown guide</a>
                <a href="/plain" type="text/plain">Text guide</a>
            </body></html>
        """.trimIndent().encodeToByteArray())
        page("/fetch", "application/octet-stream", "# Chapter\n\nA guide.".encodeToByteArray())
        page("/plain", "application/octet-stream; charset=windows-1252",
            "Café".toByteArray(Charset.forName("windows-1252")), "attachment; filename=\"Plain.txt\"")
        server.start()
        try {
            val root = "http://127.0.0.1:" + server.address.port
            val landing = loaded(repositories.imports.importSharedUrl("$root/landing.md").last()) as BookUrlImportResult.WebPage
            assertEquals(listOf("Markdown guide", "Text guide"), landing.downloads.map { it.label })
            val link = landing.downloads.first()
            val markdownId = loaded(repositories.imports.import(
                BookImportSource.Url(link.url, link.suggestedName, link.suggestedContentType)
            ).last())
            val markdownBook = assertNotNull(repositories.books.open(markdownId))
            assertEquals(BookFormat.MARKDOWN, markdownBook.format)
            assertEquals("guide", markdownBook.metadata.title)
            val plainId = loaded(repositories.imports.import(BookImportSource.Url(landing.downloads.last().url)).last())
            val plain = assertNotNull(repositories.books.open(plainId))
            assertEquals(BookFormat.TXT, plain.format)
            assertEquals("Plain", plain.metadata.title)
            assertEquals("Café", repositories.books.loadChunks(plainId, plain.sections.single().id, 0, 1).single().text)
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun importsStandaloneHtmlExtensionsAndPreservesLegacyEncodingAndStyles() = runBlocking {
        val (repositories, _) = setup()
        for (extension in listOf("html", "HTM", "xhtml")) {
            val xhtml = extension == "xhtml"
            val namespace = if (xhtml) " xmlns=\"http://www.w3.org/1999/xhtml\"" else ""
            val script = if (xhtml) "<script />" else ""
            val bytes = """
                <?xml version="1.0" encoding="windows-1251"?>
                <html$namespace xml:lang="ru" dir="rtl">
                  <head><title>Книга $extension</title><meta name="author" content="Автор" />
                    <style>.chapter > p { text-align: center; }</style>
                  </head>
                  <body><div class="chapter"><h1 id="chapter">Глава</h1>
                    $script
                    <p><em>Привет</em> <a href="#chapter">назад</a></p>
                    <img src="local.png" alt="Рисунок" />
                    <script>discarded()</script>
                  </div></body>
                </html>
            """.trimIndent().toByteArray(Charset.forName("windows-1251"))
            val id = loaded(repositories.imports.import(file(bytes, "book.$extension")).last())
            val book = assertNotNull(repositories.books.open(id))
            assertEquals(BookFormat.HTML, book.format)
            assertEquals("Книга $extension", book.metadata.title)
            assertEquals(listOf("Автор"), book.metadata.authors)
            assertEquals("ru", book.metadata.language)
            assertEquals(BookNavigationProvenance.HEADING, book.navigation.single().provenance)
            val section = book.sections.single()
            assertEquals(1, section.stylesheetAssetIds.size)
            val chunks = repositories.books.loadChunks(id, section.id, 0, section.chunkCount.toInt())
            assertTrue(chunks.any { "Привет назад" in it.text })
            assertFalse(chunks.any { "discarded" in it.text })
            assertTrue(chunks.flatMap { it.style.blocks }.any { it.styles["text-align"] == "center" })
            val spans = chunks.flatMap { it.style.spans }
            assertTrue(spans.any { it.tag == "em" })
            assertEquals("Рисунок", spans.single { it.tag == "img" }.attributes["alt"])
            val target = assertNotNull(spans.single { it.link != null }.link?.target)
            assertEquals(book.navigation.single().locator, repositories.books.resolve(id, target))
        }
    }

    @Test
    fun streamsWrappedHtmlWithNestedContentsAndEmbeddedImage() = runBlocking {
        val (repositories, _) = setup()
        val longRun = "x".repeat(HTML_TREE_BYTES.toInt()) + "🙂"
        val svg = ("""<svg xmlns="http://www.w3.org/2000/svg" width="1" height="1">""" +
            " ".repeat(768 * 1024) + "</svg>").encodeToByteArray()
        val pixels = Base64.getEncoder().encodeToString(svg)
        val bytes = """
            <!doctype html><html lang="en"><head><title>Whole book</title></head><body>
              <nav role="doc-toc"><ol><li><a href="#start">Start</a>
                <ol><li><a href="#chapter%20two">Continue</a></li><li><a href="#missing">Missing</a></li></ol>
              </li></ol></nav>
              <main><div><h1 id="start">Start</h1><p><strong>$longRun</strong></p>
                <img alt="Embedded artwork" src="data:image/svg+xml;base64,$pixels" />
                <a name="chapter two"></a><h2>Second chapter</h2><p id="end">Finished.</p>
              </div></main>
            </body></html>
        """.trimIndent().encodeToByteArray()
        val id = loaded(repositories.imports.import(file(bytes, "whole.html")).last())
        val book = assertNotNull(repositories.books.open(id))
        val outline = book.navigation
        assertEquals(listOf("Start", "Continue", "Missing"), outline.map { it.label })
        assertEquals(outline.first().id, outline[1].parentId)
        assertNull(outline.last().locator)
        val secondChapter = assertNotNull(outline[1].locator)
        assertTrue(secondChapter.chunkIndex > 100)
        val section = book.sections.single()
        val chunks = (0L until section.chunkCount step 16).flatMap {
            repositories.books.loadChunks(id, section.id, it, 16)
        }
        assertTrue(chunks.all { it.text.length <= MAX_BOOK_CHUNK_LENGTH })
        val strongText = chunks.flatMap { chunk ->
            chunk.style.spans.filter { it.tag == "strong" }.map { chunk.text.substring(it.start, it.end) }
        }.joinToString("")
        assertEquals(longRun, strongText)
        val image = chunks.flatMap { it.style.spans }.single { it.tag == "img" }
        val asset = assertNotNull(repositories.books.asset(id, assertNotNull(image.attributes["assetId"])))
        assertEquals(svg.size.toLong(), asset.byteCount)
        val targetText = chunks[secondChapter.chunkIndex.toInt()].text.substring(secondChapter.utf16Offset)
        assertTrue(targetText.startsWith("Second chapter"))
    }

    @Test
    fun importsSharedHtmlFromStageAndResolvesRelativeLinksAgainstTheFinalUrl() = runBlocking<Unit> {
        val (repositories, _) = setup()
        val requests = AtomicInteger()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/share") { exchange ->
            exchange.responseHeaders.add("Location", "/books/edition")
            exchange.sendResponseHeaders(302, -1)
            exchange.close()
        }
        server.createContext("/books/edition") { exchange ->
            requests.incrementAndGet()
            val page = """<!doctype html><html><body><h1>Book</h1><a href="reference">Reference</a>
                <a download="other.epub" href="download">EPUB edition</a></body></html>""".encodeToByteArray()
            exchange.responseHeaders.add("Content-Type", "application/octet-stream")
            exchange.sendResponseHeaders(200, page.size.toLong())
            exchange.responseBody.use { it.write(page) }
        }
        server.start()
        try {
            val base = "http://127.0.0.1:" + server.address.port
            val url = "$base/share"
            val page = loaded(repositories.imports.importSharedUrl(url).last()) as BookUrlImportResult.WebPage
            assertEquals(listOf("EPUB edition"), page.downloads.map { it.label })
            val id = loaded(repositories.imports.import(BookImportSource.Url(url, stagedId = page.stagedId)).last())
            assertEquals(1, requests.get())
            val book = assertNotNull(repositories.books.open(id))
            assertEquals(BookFormat.HTML, book.format)
            val section = book.sections.single()
            val chunk = repositories.books.loadChunks(id, section.id, 0, 1).first()
            assertTrue(chunk.style.spans.any { it.link?.externalUrl == "$base/books/reference" })
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun rejectsInvalidFb2AndLeavesNoPendingBooks() = runBlocking<Unit> {
        val (repositories, database) = setup()
        val fb2 = """<FictionBook xmlns="$FB2_NAMESPACE"><body><section><p>Book</p></section></body></FictionBook>"""
        val invalid = listOf(
            fb2.replace(FB2_NAMESPACE, "urn:other").toByteArray() to BookImportException.Reason.UNSUPPORTED_FORMAT,
            zippedBook("one.fb2" to fb2.toByteArray(), "two.fb2" to fb2.toByteArray()) to BookImportException.Reason.UNSUPPORTED_FORMAT,
            zippedBook("../outside.fb2" to fb2.toByteArray()) to BookImportException.Reason.CORRUPT,
            """<!DOCTYPE FictionBook SYSTEM "file:///missing.dtd">$fb2""".toByteArray() to BookImportException.Reason.CORRUPT,
            fb2.substringBefore("</FictionBook>").toByteArray() to BookImportException.Reason.CORRUPT,
        )
        for ((bytes, reason) in invalid) {
            val error = repositories.imports.import(file(bytes)).last().throwable() as BookImportException
            assertEquals(reason, error.reason, error.message)
        }
        assertTrue(database.books.pending().isEmpty())
        assertTrue(loaded(repositories.books.summaries.first { it.isLoadedOrError() }).isEmpty())
    }

    private fun zippedBook(vararg entries: Pair<String, ByteArray>): ByteArray {
        val output = ByteArrayOutputStream()
        ZipOutputStream(output).use { zip ->
            for ((name, bytes) in entries) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
        return output.toByteArray()
    }

    private fun setup(): Pair<AndroidBookRepositories, AppDatabase> {
        val context = RuntimeEnvironment.getApplication()
        val time = TimeSourceImpl()
        val database = AppDatabase(DatabaseDriverFactory(context), time)
        return AndroidBookRepositories(database, FileSystem.SYSTEM, folder.root.toOkioPath(), time) to database
    }

    private fun file(bytes: ByteArray, name: String = "mislabelled.bin") =
        BookImportSource.File(name) { Buffer().write(bytes) }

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
