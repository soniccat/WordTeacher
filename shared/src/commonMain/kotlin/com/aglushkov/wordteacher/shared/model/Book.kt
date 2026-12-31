package com.aglushkov.wordteacher.shared.model

import kotlinx.serialization.Serializable
import okio.Path

enum class BookFormat { EPUB, FB2, TXT, MARKDOWN, HTML }

enum class BookSourceKind { FILE, URL }

data class BookMetadata(
    val title: String,
    val authors: List<String> = emptyList(),
    val language: String? = null,
    val publisher: String? = null,
    val identifier: String? = null,
    val description: String? = null,
)

data class BookSummary(
    val id: Long,
    val title: String,
    val authors: List<String>,
    val language: String?,
    val format: BookFormat,
    val addedAt: Long,
    val isComplete: Boolean,
    val coverAssetId: String?,
    val lastReadAt: Long?,
)

data class Book(
    val id: Long,
    val metadata: BookMetadata,
    val format: BookFormat,
    val sourceKind: BookSourceKind,
    val source: String?,
    val addedAt: Long,
    val isComplete: Boolean,
    val coverAssetId: String?,
    val contentVersion: Long,
    val styleVersion: Long,
    val sections: List<BookSection>,
    val navigation: List<BookNavigationEntry>,
    val progress: BookReadingProgress?,
)

data class BookSection(
    val id: Long,
    val orderIndex: Long,
    val label: String?,
    val resourceKey: String,
    val language: String?,
    val isLinear: Boolean,
    val stylesheetAssetIds: List<String> = emptyList(),
    val mediaOverlayAssetId: String? = null,
    val chunkCount: Long = 0,
)

data class BookChunk(
    val sectionId: Long,
    val index: Long,
    val text: String,
    val style: BookStyle,
)

@Serializable
data class BookStyle(
    val blocks: List<BookBlock>,
    val spans: List<BookSpan>,
)

@Serializable
data class BookBlock(
    val start: Int,
    val end: Int,
    val tag: String,
    val elementId: Long,
    val attributes: Map<String, String> = emptyMap(),
    val styles: Map<String, String> = emptyMap(),
    val ancestors: List<BookBlockContext> = emptyList(),
    val continuedFromPrevious: Boolean = false,
    val continuesInNext: Boolean = false,
)

@Serializable
data class BookBlockContext(
    val elementId: Long,
    val tag: String,
    val attributes: Map<String, String> = emptyMap(),
    val styles: Map<String, String> = emptyMap(),
)

@Serializable
data class BookSpan(
    val start: Int,
    val end: Int,
    val tag: String,
    val attributes: Map<String, String> = emptyMap(),
    val styles: Map<String, String> = emptyMap(),
    val link: BookLink? = null,
)

@Serializable
data class BookLink(
    val originalHref: String,
    val target: BookTarget? = null,
    val externalUrl: String? = null,
)

@Serializable
data class BookTarget(val resourceKey: String, val fragmentId: String = "")

@Serializable
data class BookLocator(val sectionId: Long, val chunkIndex: Long, val utf16Offset: Int = 0)

enum class BookNavigationKind { TOC, LANDMARK, PAGE_LABEL }

enum class BookNavigationProvenance { AUTHORED, HEADING }

data class BookNavigationEntry(
    val id: Long,
    val parentId: Long?,
    val siblingOrder: Long,
    val label: String,
    val kind: BookNavigationKind,
    val provenance: BookNavigationProvenance,
    val originalHref: String?,
    val target: BookTarget?,
    val locator: BookLocator?,
)

data class BookReadingProgress(
    val locator: BookLocator,
    val contentVersion: Long,
    val updatedAt: Long,
    val sourceTarget: BookTarget? = null,
    val textContext: String? = null,
)

data class BookAsset(
    val id: String,
    val resourceKey: String?,
    val mimeType: String,
    val path: Path,
    val byteCount: Long,
    val width: Int?,
    val height: Int?,
)
