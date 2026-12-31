package com.aglushkov.wordteacher.shared.general.article_parser

import com.aglushkov.wordteacher.shared.model.ArticleImage
import com.aglushkov.wordteacher.shared.model.ArticleVideo
import com.aglushkov.wordteacher.shared.model.BlockKind
import com.aglushkov.wordteacher.shared.model.InlineKind
import com.aglushkov.wordteacher.shared.model.nlp.NLPSpan
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class ArticleDraft(
    val text: String,
    val blocks: List<DraftBlock> = emptyList(),
    val spans: List<DraftSpan> = emptyList(),
    val anchors: List<DraftAnchor> = emptyList(),
) {
    fun withText(text: String): ArticleDraft = if (this.text == text) this else ArticleDraft(text)

    companion object {
        // The bundled sample is plain text with paired heading markers.
        fun sample(text: String): ArticleDraft {
            val result = StringBuilder()
            val spans = mutableListOf<DraftSpan>()
            var cursor = 0
            for (match in sampleHeading.findAll(text)) {
                result.append(text, cursor, match.range.first)
                val start = result.length
                result.append(match.groupValues[2])
                spans += DraftSpan(start, result.length, DraftStyle.Heading(match.groupValues[1].toInt()))
                cursor = match.range.last + 1
            }
            result.append(text, cursor, text.length)
            return ArticleDraft(result.toString(), spans = spans)
        }

        private val sampleHeading = Regex("""<h([1-6])>(.*?)</h\1>""", RegexOption.DOT_MATCHES_ALL)
    }
}

@Serializable
data class DraftBlock(
    val id: Int,
    override val start: Int,
    override val end: Int,
    val preformatted: Boolean = false,
) : NLPSpan

@Serializable
data class DraftSpan(
    override val start: Int,
    override val end: Int,
    val style: DraftStyle,
) : NLPSpan

@Serializable
sealed interface DraftStyle {
    @Serializable
    @SerialName("heading")
    data class Heading(val size: Int) : DraftStyle

    @Serializable
    @SerialName("inline")
    data class Inline(val kind: InlineKind) : DraftStyle

    @Serializable
    @SerialName("link")
    data class Link(val url: String) : DraftStyle

    @Serializable
    @SerialName("block")
    data class Block(
        val id: Int,
        val kind: BlockKind,
        val depth: Int,
        val listLabel: String? = null,
    ) : DraftStyle
}

@Serializable
data class DraftAnchor(
    val offset: Int,
    val blockId: Int,
    val order: Int,
    val image: ArticleImage? = null,
    val video: ArticleVideo? = null,
)
