package com.aglushkov.wordteacher.shared.features.book

import com.aglushkov.wordteacher.shared.model.BookLocator
import com.aglushkov.wordteacher.shared.model.BookSection

data class BookChunkKey(val sectionId: Long, val chunkIndex: Long) {
    fun locator(offset: Int = 0) = BookLocator(sectionId, chunkIndex, offset)
}

class BookReaderIndex(sections: List<BookSection>) {
    private data class SectionRange(val section: BookSection, val start: Int, val end: Int)

    private val ranges = buildList {
        var offset = 0
        for (section in sections) {
            if (section.chunkCount == 0L) continue
            val end = offset + section.chunkCount.toInt()
            add(SectionRange(section, offset, end))
            offset = end
        }
    }
    private val bySection = ranges.associateBy { it.section.id }
    val size = ranges.lastOrNull()?.end ?: 0

    fun keyAt(index: Int): BookChunkKey? {
        val section = sectionRangeAt(index) ?: return null
        return BookChunkKey(section.section.id, (index - section.start).toLong())
    }

    fun sectionAt(index: Int): BookSection? = sectionRangeAt(index)?.section

    fun indexOf(key: BookChunkKey): Int? {
        val range = bySection[key.sectionId] ?: return null
        if (key.chunkIndex !in 0L until range.section.chunkCount) return null
        return range.start + key.chunkIndex.toInt()
    }

    private fun sectionRangeAt(index: Int): SectionRange? {
        if (index !in 0 until size) return null
        val match = ranges.binarySearch {
            when {
                index < it.start -> 1
                index >= it.end -> -1
                else -> 0
            }
        }
        return ranges.getOrNull(match)
    }
}

internal fun BookLocator.chunkKey() = BookChunkKey(sectionId, chunkIndex)
