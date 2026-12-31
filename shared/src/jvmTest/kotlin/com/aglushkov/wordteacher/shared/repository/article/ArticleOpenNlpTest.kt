package com.aglushkov.wordteacher.shared.repository.article

import com.aglushkov.wordteacher.shared.general.article_parser.ArticleDraft
import com.aglushkov.wordteacher.shared.general.article_parser.ArticleParser
import com.aglushkov.wordteacher.shared.model.nlp.SentenceSpan
import opennlp.tools.sentdetect.SentenceDetectorME
import opennlp.tools.sentdetect.SentenceModel
import opennlp.tools.tokenize.TokenizerME
import opennlp.tools.tokenize.TokenizerModel
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ArticleOpenNlpTest {
    @Test
    fun projectedMarkupMatchesTokenOffsetsFromTheBundledModels() {
        val tokenizer = raw.resolve("en_token.bin").inputStream().use { TokenizerME(TokenizerModel(it)) }
        val projected = ArticleParser().parseFragment(
            """<h3>Untitled heading</h3><p>😀 “A <b>bright</b> bird.” <a href="https://example.com/">Another bird</a>.</p>""",
        ).projectSentences(::detect)
        assertEquals("Untitled heading", projected.sentences.first())
        val strong = projected.style.inlineSpans.single()
        val sentence = projected.sentences[strong.sentenceIndex]
        val token = tokenizer.tokenizePos(sentence).single { sentence.substring(it.start, it.end) == "bright" }
        assertEquals(token.start to token.end, strong.start to strong.end)
        assertEquals(0, projected.style.headers.single().sentenceIndex)
        assertEquals(listOf(0 to 1, 1 to projected.sentences.size), projected.style.paragraphs.map { it.start to it.end })
    }

    @Test
    fun bundledSampleKeepsItsHeadingMarkersAsStyles() {
        val source = raw.resolve("article_sample").readText()
        val draft = ArticleDraft.sample(source)
        val article = draft.projectSentences(::detect)
        assertEquals(source.count { it == '\n' }, draft.text.count { it == '\n' })
        assertEquals("CORECURSIVE #099", article.sentences.first())
        assertEquals(1, article.style.headers.first().size)
        assertTrue(article.sentences.none { it.contains("<h1>") || it.contains("<h2>") })
    }

    private val raw = File("../android_app/src/main/res/raw")
    private val sentenceDetector by lazy {
        raw.resolve("en_sent.bin").inputStream().use { SentenceDetectorME(SentenceModel(it)) }
    }

    private fun detect(text: String): List<SentenceSpan> =
        sentenceDetector.sentPosDetect(text).map { SentenceSpan(it.start, it.end) }
}
