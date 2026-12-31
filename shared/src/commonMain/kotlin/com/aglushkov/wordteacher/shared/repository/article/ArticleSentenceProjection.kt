package com.aglushkov.wordteacher.shared.repository.article

import com.aglushkov.wordteacher.shared.general.article_parser.ArticleDraft
import com.aglushkov.wordteacher.shared.general.article_parser.DraftBlock
import com.aglushkov.wordteacher.shared.general.article_parser.DraftStyle
import com.aglushkov.wordteacher.shared.general.article_parser.isArticleWhitespace
import com.aglushkov.wordteacher.shared.model.ArticleStyle
import com.aglushkov.wordteacher.shared.model.BlockSpan
import com.aglushkov.wordteacher.shared.model.Header
import com.aglushkov.wordteacher.shared.model.ImageAnchor
import com.aglushkov.wordteacher.shared.model.InlineSpan
import com.aglushkov.wordteacher.shared.model.LineBreak
import com.aglushkov.wordteacher.shared.model.LinkSpan
import com.aglushkov.wordteacher.shared.model.Paragraph
import com.aglushkov.wordteacher.shared.model.VideoAnchor
import com.aglushkov.wordteacher.shared.model.nlp.NLPSpan
import com.aglushkov.wordteacher.shared.model.nlp.SentenceSpan

internal data class ProjectedArticle(val sentences: List<String>, val style: ArticleStyle)

internal fun ArticleDraft.projectSentences(
    detect: (String) -> List<SentenceSpan>,
): ProjectedArticle {
    val normalized = normalizeArticleText(text)
    val prose = normalized.text
    val sentenceSpans = mutableListOf<SentenceSpan>()
    val paragraphs = mutableListOf<Paragraph>()

    val sourceBlocks = blocks.ifEmpty { proseBlocks(text) }
    for (block in sourceBlocks) {
        val start = normalized.offset(block.start)
        val end = normalized.offset(block.end, end = true)
        val body = prose.substring(start, end)
        if (body.all(Char::isArticleWhitespace)) continue
        val spans = detect(body).filter { span ->
            (span.start until span.end).any { !body[it].isArticleWhitespace() }
        }.ifEmpty { listOf(SentenceSpan(0, body.length)) }
        val firstSentence = sentenceSpans.size
        for ((i, span) in spans.withIndex()) {
            var from: Int
            var to: Int
            if (block.preformatted) {
                from = if (i == 0) 0 else span.start
                to = spans.getOrNull(i + 1)?.start ?: body.length
            } else {
                from = span.start
                to = span.end
                while (from < to && body[from].isArticleWhitespace()) from++
                while (to > from && body[to - 1].isArticleWhitespace()) to--
            }
            if (from < to) sentenceSpans += SentenceSpan(start + from, start + to)
        }
        if (firstSentence < sentenceSpans.size) {
            paragraphs += Paragraph(firstSentence, sentenceSpans.size, block.id.takeIf { blocks.isNotEmpty() })
        }
    }

    val headers = mutableListOf<Header>()
    val inlineSpans = mutableListOf<InlineSpan>()
    val links = mutableListOf<LinkSpan>()
    val blockSpans = mutableListOf<BlockSpan>()
    for (span in spans.sortedWith(compareBy({ it.start }, { -it.end }))) {
        val start = normalized.offset(span.start)
        val end = normalized.offset(span.end, end = true)
        var index = sentenceSpans.firstEndingAfter(start)
        while (index < sentenceSpans.size) {
            val sentence = sentenceSpans[index]
            if (sentence.start >= end) break
            val localStart = maxOf(start, sentence.start) - sentence.start
            val localEnd = minOf(end, sentence.end) - sentence.start
            if (localStart < localEnd) {
                when (val style = span.style) {
                    is DraftStyle.Heading -> headers += Header(style.size, index, localStart, localEnd)
                    is DraftStyle.Inline -> inlineSpans += InlineSpan(index, localStart, localEnd, style.kind)
                    is DraftStyle.Link -> links += LinkSpan(index, localStart, localEnd, style.url)
                    is DraftStyle.Block -> blockSpans += BlockSpan(
                        index, localStart, localEnd, style.id, style.kind, style.depth, style.listLabel,
                    )
                }
            }
            index++
        }
    }

    val lineBreaks = mutableListOf<LineBreak>()
    val images = mutableListOf<ImageAnchor>()
    val videos = mutableListOf<VideoAnchor>()
    for (anchor in anchors) {
        val position = normalized.offset(anchor.offset)
        val index = sentenceSpans.firstEndingAfter(position).coerceAtMost(sentenceSpans.lastIndex)
        val sentence = sentenceSpans.getOrNull(index)
        val local = sentence?.let { (position - it.start).coerceIn(0, it.length) } ?: 0
        val sentenceIndex = index.takeIf { sentence != null }
        when {
            anchor.image != null -> images += ImageAnchor(sentenceIndex, local, anchor.blockId, anchor.order, anchor.image)
            anchor.video != null -> videos += VideoAnchor(sentenceIndex, local, anchor.blockId, anchor.order, anchor.video)
            else -> {
                val hasNewline = sentence != null && position in sentence.start until sentence.end && prose[position] == '\n'
                lineBreaks += LineBreak(sentenceIndex, local, anchor.blockId, anchor.order, hasNewline)
            }
        }
    }

    return ProjectedArticle(
        sentenceSpans.map { prose.substring(it.start, it.end) },
        ArticleStyle(paragraphs, headers, inlineSpans, links, blockSpans, lineBreaks, images, videos),
    )
}

private fun List<SentenceSpan>.firstEndingAfter(position: Int): Int {
    val index = binarySearch { if (it.end <= position) -1 else 1 }
    return -index - 1
}

private fun proseBlocks(text: String): List<DraftBlock> = buildList {
    var start = 0
    for ((index, char) in text.withIndex()) {
        if (char == '\r' || char == '\n') {
            if (start < index) add(DraftBlock(size, start, index))
            start = index + 1
        }
    }
    if (start < text.length) add(DraftBlock(size, start, text.length))
}

private data class Replacement(override val start: Int, override val end: Int, val output: Int) : NLPSpan

private class NormalizedArticle(val text: String, private val replacements: List<Replacement>) {
    fun offset(position: Int, end: Boolean = false): Int {
        val index = replacements.binarySearchBy(position) { it.start }
        if (index >= 0) return replacements[index].output
        val previous = replacements.getOrNull(-index - 2) ?: return position
        return previous.output + when {
            position >= previous.end -> 1 + position - previous.end
            end -> 1
            else -> 0
        }
    }
}

private fun normalizeArticleText(text: String): NormalizedArticle {
    val replacements = mutableListOf<Replacement>()
    val result = buildString(text.length) {
        var cursor = 0
        for (match in articleNormalization.findAll(text)) {
            append(text, cursor, match.range.first)
            cursor = match.range.last + 1
            replacements += Replacement(match.range.first, cursor, length)
            append(if (match.value[0].isSurrogate()) ' ' else '"')
        }
        append(text, cursor, text.length)
    }
    return NormalizedArticle(result, replacements)
}

// Quote pairs used by the article importer and the emoji ranges used by OpenNLP 2.x.
private val articleNormalization = Regex("""``|''|[\u0093\u0094\u201C\u201D]|[\uD83C-\uDBFF\uDC00-\uDFFF]+""")
