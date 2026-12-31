package com.aglushkov.wordteacher.shared.repository.article

import com.aglushkov.wordteacher.shared.features.article.vm.ArticleImageViewItem
import com.aglushkov.wordteacher.shared.features.article.vm.ArticleVideoViewItem
import com.aglushkov.wordteacher.shared.features.article.vm.ParagraphPart
import com.aglushkov.wordteacher.shared.features.article.vm.ParagraphViewItem
import com.aglushkov.wordteacher.shared.features.article.vm.readerItems
import com.aglushkov.wordteacher.shared.general.article_parser.ArticleDraft
import com.aglushkov.wordteacher.shared.general.article_parser.ArticleParser
import com.aglushkov.wordteacher.shared.model.Article
import com.aglushkov.wordteacher.shared.model.ArticleStyle
import com.aglushkov.wordteacher.shared.model.BlockKind
import com.aglushkov.wordteacher.shared.model.Header
import com.aglushkov.wordteacher.shared.model.InlineKind
import com.aglushkov.wordteacher.shared.model.Paragraph
import com.aglushkov.wordteacher.shared.model.nlp.NLPSentence
import com.aglushkov.wordteacher.shared.model.nlp.SentenceSpan
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class ArticleDraftTest {
    @Test
    fun repairsHtmlAndProjectsNestedSpansInEachSentence() {
        val draft = ArticleParser().parseFragment(
            """<p>A <strong>small &amp; <em title="a > b">bright</em></strong> bird.<p>
               <b>First. Second.</b><div hidden>omit</div><template><p>omit</p></template>
               <p>Unpunctuated <u>block</u><p>Another &amp;amp; block""",
        )
        val article = draft.projectSentences(::detectPeriods)
        assertEquals(
            listOf("A small & bright bird.", "First.", "Second.", "Unpunctuated block", "Another &amp; block"),
            article.sentences,
        )
        assertEquals(listOf(0 to 1, 1 to 3, 3 to 4, 4 to 5), article.style.paragraphs.map { it.start to it.end })
        val strong = article.style.inlineSpans.filter { it.kind == InlineKind.Strong }
        assertEquals(listOf("small & bright", "First.", "Second."), strong.map {
            article.sentences[it.sentenceIndex].substring(it.start, it.end)
        })
        val em = article.style.inlineSpans.single { it.kind == InlineKind.Emphasis }
        assertEquals(2 to 16, strong.first().let { it.start to it.end })
        assertEquals(10 to 16, em.start to em.end)
    }

    @Test
    fun normalizesAcrossNodesBeforeDetectionAndKeepsPreformattedWhitespace() {
        val draft = ArticleParser().parseFragment(
            """<p>  <b>😀</b><i>😁</i> '<u>'quoted</u>’’ <a href="/x">word</a>  </p><pre>  a
               | b
               |  c</pre>""".trimMargin(),
            "https://example.com/articles/read",
        )
        val detected = mutableListOf<String>()
        val article = draft.projectSentences {
            detected += it
            if (it.contains('\n')) listOf(SentenceSpan(2, 3), SentenceSpan(5, 6), SentenceSpan(9, it.length))
            else listOf(SentenceSpan(0, it.length))
        }
        assertEquals("  \"quoted’’ word", detected.first())
        assertEquals("\"quoted’’ word", article.sentences.first())
        val link = article.style.linkSpans.single()
        assertEquals("word", article.sentences[link.sentenceIndex].substring(link.start, link.end))
        assertEquals("  a\n b\n  c", article.sentences.drop(1).joinToString(""))
        assertTrue(article.style.blockSpans.any { it.kind == BlockKind.Preformatted })
    }

    @Test
    fun keepsBlankPreformattedLinesWithoutSendingWhitespaceOnlySentencesToNlp() {
        val draft = ArticleParser().parseFragment("<pre>  first\n   \n  second\n</pre>")
        val projected = draft.projectSentences {
            listOf(SentenceSpan(2, 7), SentenceSpan(8, 11), SentenceSpan(12, 20))
        }
        assertEquals(listOf("  first\n   \n", "  second\n"), projected.sentences)
    }

    @Test
    fun resolvesBaseKeepsBlocksAndPreservesOrderedMedia() {
        val parsed = ArticleParser().parse(
            """<head><title>Rich article</title><base href="/content/"></head>
               <article><h2>Title. Again.</h2><p>Before <img src="first.png?size=1" alt="First" width="640" height="480">word<br>last
               <figure><img src="second.jpg"><img src="third.jpg"><figcaption>A caption</figcaption></figure>
               <ol reversed><li>Outer<ul><li>Inner</ul><li value="7">Next</ol>
               <blockquote>Quoted <a href="../page?q=1">page</a></blockquote>
               <table><tr><td>Cell A<td>Cell B</table></article>""",
            "https://example.com/final/page",
        )
        assertEquals("Rich article", parsed.title)
        assertEquals("https://example.com/final/page", parsed.pageUrl)
        val article = parsed.draft.projectSentences(::detectPeriods)
        assertEquals(
            listOf("Title.", "Again.", "Before word\nlast", "A caption", "Outer", "Inner", "Next", "Quoted page", "Cell A", "Cell B"),
            article.sentences,
        )
        assertEquals(listOf("2.", "•", "7."), article.style.blockSpans
            .filter { it.kind == BlockKind.ListItem }.distinctBy { it.blockId }.map { it.listLabel })
        assertEquals(listOf("Title.", "Again."), article.style.headers.map {
            article.sentences[it.sentenceIndex].substring(it.start, it.end)
        })
        assertEquals("https://example.com/page?q=1", article.style.linkSpans.single().url)
        val images = article.style.images
        assertEquals(
            listOf("first.png?size=1", "second.jpg", "third.jpg").map { "https://example.com/content/$it" },
            images.map { it.source.url },
        )
        assertEquals(6, images.first().start)
        assertEquals(640, images.first().source.width)
        assertEquals(images[1].blockId, images[2].blockId)
        assertEquals(11, article.style.lineBreaks.single().start)
        assertTrue(article.style.lineBreaks.single().hasNewline)
        assertEquals(images.map { it.start }, images.map { it.end })

        val rows = article.readerRows()
        val mediaPositions = rows.mapIndexedNotNull { i, row -> i.takeIf { row is ArticleImageViewItem } }
        assertEquals(mediaPositions[1] + 1, mediaPositions[2])
        val afterInlineImage = rows[mediaPositions.first() + 1] as ParagraphViewItem
        val word = afterInlineImage.items.first() as ParagraphPart.Text
        assertEquals(" word", word.source.sentence.text.substring(word.start, word.end))
        assertEquals(7, word.source.sentence.text.indexOf("word"))
        val afterFigures = rows[mediaPositions.last() + 1] as ParagraphViewItem
        assertEquals("A caption", (afterFigures.items.first() as ParagraphPart.Text).source.sentence.text)
    }

    @Test
    fun projectsTrimmedGapAnchorsAndSupportsImageOnlyArticles() {
        val draft = ArticleParser().parseFragment(
            """<figure><img src="a.png"></figure><p><img src="b.png"> Main.  <br><img src="c.png"> Last.</p><img src="d.png">""",
            "https://example.com/",
        )
        val projected = draft.projectSentences { body ->
            listOf(SentenceSpan(0, 5), SentenceSpan(body.indexOf("Last."), body.length))
        }
        assertEquals(listOf("Main.", "Last."), projected.sentences)
        assertEquals(listOf(0 to 0, 0 to 0, 1 to 0, 1 to 5), projected.style.images.map { it.sentenceIndex to it.start })
        val br = projected.style.lineBreaks.single()
        assertEquals(1 to 0, br.sentenceIndex to br.start)

        val onlyImage = ArticleParser().parseFragment("""<img src="https://example.com/photo">""")
            .projectSentences { error("An image must never reach the sentence detector") }
        val anchor = onlyImage.style.images.single()
        assertEquals(null, anchor.sentenceIndex)
        assertEquals(anchor, (onlyImage.readerRows().single() as ArticleImageViewItem).firstItem())
    }

    @Test
    fun keepsVideoInArticleOrderAndResolvesGhostCardPoster() {
        val parsed = ArticleParser().parse(
            """<base href="/assets/"><div><p>Before <img src="first.png">
               <video src="first.mp4" poster="data:image/gif;base64,R0lGODlh" width="1920" height="1080"
                      style="aspect-ratio: 1920 / 1080; background: transparent url('preview.png') center / cover;">
                 <source src="javascript:alert(1)"><source src="first.mp4"><source src="second.webm">
                 Hidden fallback text and <img src="fallback.png">
               </video> after.</p>
               <video poster="poster.png"><source src="third.mp4"></video>
               <video hidden src="hidden.mp4"></video><video src="file:///clip.mp4"><p>Fallback.</p></video></div>""",
            "https://example.com/post/",
        )
        val article = parsed.draft.projectSentences(::detectPeriods)
        assertEquals(listOf("Before after.", "Fallback."), article.sentences)
        val (first, second) = article.style.videos
        assertEquals(listOf("https://example.com/assets/first.mp4", "https://example.com/assets/second.webm"), first.source.urls)
        assertEquals("https://example.com/assets/preview.png", first.source.posterUrl)
        assertEquals(1920 to 1080, first.source.width to first.source.height)
        assertEquals(0 to 6, first.sentenceIndex to first.start)
        assertEquals(listOf("https://example.com/assets/third.mp4"), second.source.urls)
        assertEquals("https://example.com/assets/poster.png", second.source.posterUrl)
        val rows = article.readerRows()
        assertEquals(
            listOf(ParagraphViewItem.Type, ArticleImageViewItem.Type, ArticleVideoViewItem.Type,
                ParagraphViewItem.Type, ArticleVideoViewItem.Type, ParagraphViewItem.Type),
            rows.map { it.type },
        )
        assertEquals(article.style, Json.decodeFromString<ArticleStyle>(Json.encodeToString(article.style)))
    }

    @Test
    fun preservesVideoOnlyArticleAcrossDraftSerialization() {
        val draft = ArticleParser().parseFragment("""<video><source src="https://example.com/video.mp4"></video>""")
        val restored = Json.decodeFromString<ArticleDraft>(Json.encodeToString(draft))
        val article = restored.projectSentences { error("A video must never reach the sentence detector") }
        val anchor = article.style.videos.single()
        assertEquals(null, anchor.sentenceIndex)
        assertEquals(anchor, (article.readerRows().single() as ArticleVideoViewItem).firstItem())
    }

    @Test
    fun preservesPlainTextAndSampleAndRoundTripsLegacyAndRichStyles() {
        val plain = ArticleDraft("a < b &amp; <h2>literal</h2>\nLast")
        val article = plain.projectSentences(::detectPeriods)
        assertEquals(listOf("a < b &amp; <h2>literal</h2>", "Last"), article.sentences)
        assertTrue(article.style.headers.isEmpty())
        val sample = ArticleDraft.sample("<h2>First</h2>\n\nSecond & third")
        assertEquals("First\n\nSecond & third", sample.text)
        assertEquals(Header(2, 0, 0, 5), sample.projectSentences(::detectPeriods).style.headers.single())

        val rich = ArticleParser().parseFragment("""<h1>Title</h1><p><s>word</s><br><img src="https://example.com/p.png">""")
        assertEquals(rich, rich.withText(rich.text))
        val restored = Json.decodeFromString<ArticleDraft>(Json.encodeToString(rich))
        assertEquals(rich, restored)
        val changed = restored.withText(restored.text + " edited")
        assertEquals(ArticleDraft(restored.text + " edited"), changed)

        val legacy = """{"paragraphs":[{"start":0,"end":1}],"headers":[{"size":2,"sentenceIndex":0,"start":0,"end":4}]}"""
        assertEquals(ArticleStyle(listOf(Paragraph(0, 1)), listOf(Header(2, 0, 0, 4))), Json.decodeFromString(legacy))
        val style = restored.projectSentences(::detectPeriods).style
        assertEquals(style, Json.decodeFromString<ArticleStyle>(Json.encodeToString(style)))
        assertNotNull(style.images.single().sentenceIndex)
    }

    private fun ProjectedArticle.readerRows() = Article(
        1, "article", 0, null, false,
        sentences.mapIndexed { i, text -> NLPSentence(1, i.toLong(), text) }, style,
    ).readerItems(emptyList())

    private fun detectPeriods(text: String): List<SentenceSpan> =
        Regex("""[^.]+\.?""").findAll(text).map { SentenceSpan(it.range.first, it.range.last + 1) }.toList()
}
