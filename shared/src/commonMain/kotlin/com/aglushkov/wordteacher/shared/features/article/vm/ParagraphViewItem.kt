package com.aglushkov.wordteacher.shared.features.article.vm

import com.aglushkov.wordteacher.shared.general.item.BaseViewItem
import com.aglushkov.wordteacher.shared.model.Article
import com.aglushkov.wordteacher.shared.model.ArticleAnchor
import com.aglushkov.wordteacher.shared.model.BlockKind
import com.aglushkov.wordteacher.shared.model.BlockSpan
import com.aglushkov.wordteacher.shared.model.Header
import com.aglushkov.wordteacher.shared.model.ImageAnchor
import com.aglushkov.wordteacher.shared.model.InlineSpan
import com.aglushkov.wordteacher.shared.model.LineBreak
import com.aglushkov.wordteacher.shared.model.LinkSpan
import com.aglushkov.wordteacher.shared.model.Paragraph
import com.aglushkov.wordteacher.shared.model.VideoAnchor
import com.aglushkov.wordteacher.shared.model.nlp.NLPSentence

internal class ParagraphViewItem(
    id: Long,
    parts: List<ParagraphPart>,
    val isHeader: Boolean,
    val isBelowHeader: Boolean,
    val indent: Int,
    val isQuote: Boolean,
    val listLabel: String?,
) : BaseViewItem<ParagraphPart>(parts, Type, id) {
    companion object {
        const val Type = 201
    }
}

internal class ArticleImageViewItem(anchor: ImageAnchor) :
    BaseViewItem<ImageAnchor>(anchor, Type, -1L - anchor.order) {
    companion object {
        const val Type = 202
    }
}

internal class ArticleVideoViewItem(anchor: VideoAnchor) :
    BaseViewItem<VideoAnchor>(anchor, Type, -1L - anchor.order) {
    companion object {
        const val Type = 203
    }
}

internal sealed interface ParagraphPart {
    data class Separator(val text: String) : ParagraphPart
    data class Text(val source: ArticleSentenceView, val start: Int, val end: Int) : ParagraphPart
}

internal data class ArticleSentenceView(
    val sentence: NLPSentence,
    val annotations: List<ArticleAnnotation>,
    val headers: List<Header>,
    val inlineSpans: List<InlineSpan>,
    val links: List<LinkSpan>,
    val blocks: List<BlockSpan>,
)

internal fun Article.readerItems(annotations: List<List<ArticleAnnotation>>): List<BaseViewItem<*>> {
    val result = mutableListOf<BaseViewItem<*>>()
    val headers = style.headers.groupBy { it.sentenceIndex }
    val inlineSpans = style.inlineSpans.groupBy { it.sentenceIndex }
    val links = style.linkSpans.groupBy { it.sentenceIndex }
    val blocks = style.blockSpans.groupBy { it.sentenceIndex }
    val anchors = (style.lineBreaks + style.images + style.videos).groupBy { it.blockId }.toSortedMap()
    val labelsShown = mutableSetOf<Int>()
    var textRowCount = 0L
    var lastHeader = false

    fun addParagraph(paragraph: Paragraph?, anchors: List<ArticleAnchor>) {
        val sources = paragraph?.let {
            (it.start until it.end).mapNotNull { index ->
                sentences.getOrNull(index)?.let { sentence ->
                    ArticleSentenceView(
                        sentence, annotations.getOrNull(index).orEmpty(), headers[index].orEmpty(),
                        inlineSpans[index].orEmpty(), links[index].orEmpty(), blocks[index].orEmpty(),
                    )
                }
            }
        }.orEmpty()
        val blockStyles = sources.flatMap { it.blocks }
        val preformatted = blockStyles.any { it.kind == BlockKind.Preformatted }
        val quoteDepth = blockStyles.filter { it.kind == BlockKind.Quote }.maxOfOrNull { it.depth } ?: 0
        val listDepth = blockStyles.filter { it.kind == BlockKind.List }.maxOfOrNull { it.depth } ?: 0
        val listItem = blockStyles.filter { it.kind == BlockKind.ListItem }.maxByOrNull { it.depth }
        var label = listItem?.takeIf { labelsShown.add(it.blockId) }?.listLabel
        val isHeader = sources.isNotEmpty() && sources.all { source ->
            source.headers.any { it.start == 0 && it.end == source.sentence.text.length }
        }

        val parts = mutableListOf<ParagraphPart>()
        fun flush() {
            if (parts.isEmpty()) return
            result += ParagraphViewItem(
                Long.MIN_VALUE + textRowCount++, parts.toList(), isHeader, lastHeader,
                quoteDepth + maxOf(listDepth, listItem?.depth ?: 0), quoteDepth > 0, label,
            )
            parts.clear()
            label = null
            lastHeader = isHeader
        }

        fun emitAnchor(anchor: ArticleAnchor) {
            when (anchor) {
                is LineBreak -> parts += ParagraphPart.Separator("\n")
                is ImageAnchor -> {
                    flush()
                    result += ArticleImageViewItem(anchor)
                    lastHeader = false
                }
                is VideoAnchor -> {
                    flush()
                    result += ArticleVideoViewItem(anchor)
                    lastHeader = false
                }
            }
        }

        val ordered = anchors.sortedBy { it.order }
        if (paragraph == null || sources.isEmpty()) {
            ordered.forEach(::emitAnchor)
        } else {
            val bySentence = ordered.groupBy {
                (it.sentenceIndex ?: paragraph.start).coerceIn(paragraph.start, paragraph.end - 1)
            }
            for ((localIndex, source) in sources.withIndex()) {
                val index = paragraph.start + localIndex
                val sentenceAnchors = bySentence[index].orEmpty()
                fun offset(anchor: ArticleAnchor): Int = when {
                    anchor.sentenceIndex == index -> anchor.start.coerceIn(0, source.sentence.text.length)
                    (anchor.sentenceIndex ?: index) > index -> source.sentence.text.length
                    else -> 0
                }
                if (!preformatted && parts.lastOrNull() is ParagraphPart.Text &&
                    sentenceAnchors.firstOrNull()?.let { offset(it) == 0 } != true
                ) {
                    parts += ParagraphPart.Separator(" ")
                }
                var start = 0
                for (anchor in sentenceAnchors) {
                    val end = offset(anchor)
                    if (end > start) parts += ParagraphPart.Text(source, start, end)
                    emitAnchor(anchor)
                    start = maxOf(start, end)
                    if (anchor is LineBreak && anchor.hasNewline && anchor.sentenceIndex == index &&
                        source.sentence.text.getOrNull(end) == '\n'
                    ) {
                        start = maxOf(start, end + 1)
                    }
                }
                if (start < source.sentence.text.length) {
                    parts += ParagraphPart.Text(source, start, source.sentence.text.length)
                }
            }
        }
        flush()
    }

    val remaining = anchors.entries.iterator()
    var next = if (remaining.hasNext()) remaining.next() else null
    for (paragraph in style.paragraphs) {
        val blockId = paragraph.blockId
        while (blockId != null && next != null && next.key < blockId) {
            addParagraph(null, next.value)
            next = if (remaining.hasNext()) remaining.next() else null
        }
        if (blockId != null && next?.key == blockId) {
            addParagraph(paragraph, next.value)
            next = if (remaining.hasNext()) remaining.next() else null
        } else {
            addParagraph(paragraph, emptyList())
        }
    }
    while (next != null) {
        addParagraph(null, next.value)
        next = if (remaining.hasNext()) remaining.next() else null
    }
    return result
}
