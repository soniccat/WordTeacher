package com.aglushkov.wordteacher.shared.model

import com.aglushkov.wordteacher.shared.model.nlp.NLPSpan
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class ArticleStyle (
    @SerialName("paragraphs") val paragraphs: List<Paragraph> = emptyList(),
    @SerialName("headers") val headers: List<Header> = emptyList(),
    @SerialName("inlineSpans") val inlineSpans: List<InlineSpan> = emptyList(),
    @SerialName("linkSpans") val linkSpans: List<LinkSpan> = emptyList(),
    @SerialName("blockSpans") val blockSpans: List<BlockSpan> = emptyList(),
    @SerialName("lineBreaks") val lineBreaks: List<LineBreak> = emptyList(),
    @SerialName("images") val images: List<ImageAnchor> = emptyList(),
    @SerialName("videos") val videos: List<VideoAnchor> = emptyList(),
)

@Serializable
data class Paragraph (
    @SerialName("start") override val start: Int, // first sentence index
    @SerialName("end") override val end: Int,
    @SerialName("blockId") val blockId: Int? = null,
): NLPSpan

@Serializable
data class Header (
    @SerialName("size") val size: Int,
    @SerialName("sentenceIndex") var sentenceIndex: Int,
    @SerialName("start") override var start: Int, // first index in the sentence
    @SerialName("end") override var end: Int,
): NLPSpan


@Serializable
enum class InlineKind {
    @SerialName("strong") Strong,
    @SerialName("emphasis") Emphasis,
    @SerialName("underline") Underline,
    @SerialName("strike") Strike,
    @SerialName("code") Code,
    @SerialName("superscript") Superscript,
    @SerialName("subscript") Subscript,
}

@Serializable
enum class BlockKind {
    @SerialName("quote") Quote,
    @SerialName("list") List,
    @SerialName("listItem") ListItem,
    @SerialName("preformatted") Preformatted,
    @SerialName("figure") Figure,
    @SerialName("caption") Caption,
}

@Serializable
data class InlineSpan(
    @SerialName("sentenceIndex") val sentenceIndex: Int,
    @SerialName("start") override val start: Int,
    @SerialName("end") override val end: Int,
    @SerialName("kind") val kind: InlineKind,
) : NLPSpan

@Serializable
data class LinkSpan(
    @SerialName("sentenceIndex") val sentenceIndex: Int,
    @SerialName("start") override val start: Int,
    @SerialName("end") override val end: Int,
    @SerialName("url") val url: String,
) : NLPSpan

@Serializable
data class BlockSpan(
    @SerialName("sentenceIndex") val sentenceIndex: Int,
    @SerialName("start") override val start: Int,
    @SerialName("end") override val end: Int,
    @SerialName("blockId") val blockId: Int,
    @SerialName("kind") val kind: BlockKind,
    @SerialName("depth") val depth: Int,
    @SerialName("listLabel") val listLabel: String? = null,
) : NLPSpan

interface ArticleAnchor : NLPSpan {
    val sentenceIndex: Int?
    val blockId: Int
    val order: Int
    override val end: Int get() = start
}

@Serializable
data class LineBreak(
    @SerialName("sentenceIndex") override val sentenceIndex: Int?,
    @SerialName("start") override val start: Int,
    @SerialName("blockId") override val blockId: Int,
    @SerialName("order") override val order: Int,
    @SerialName("hasNewline") val hasNewline: Boolean = false,
) : ArticleAnchor

@Serializable
data class ImageAnchor(
    @SerialName("sentenceIndex") override val sentenceIndex: Int?,
    @SerialName("start") override val start: Int,
    @SerialName("blockId") override val blockId: Int,
    @SerialName("order") override val order: Int,
    @SerialName("source") val source: ArticleImage,
) : ArticleAnchor

@Serializable
data class ArticleImage(
    @SerialName("url") val url: String,
    @SerialName("alt") val alt: String? = null,
    @SerialName("width") val width: Int? = null,
    @SerialName("height") val height: Int? = null,
)

@Serializable
data class VideoAnchor(
    @SerialName("sentenceIndex") override val sentenceIndex: Int?,
    @SerialName("start") override val start: Int,
    @SerialName("blockId") override val blockId: Int,
    @SerialName("order") override val order: Int,
    @SerialName("source") val source: ArticleVideo,
) : ArticleAnchor

@Serializable
data class ArticleVideo(
    @SerialName("urls") val urls: List<String>,
    @SerialName("posterUrl") val posterUrl: String? = null,
    @SerialName("width") val width: Int? = null,
    @SerialName("height") val height: Int? = null,
)
