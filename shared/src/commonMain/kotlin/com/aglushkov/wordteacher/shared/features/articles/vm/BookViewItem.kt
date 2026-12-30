package com.aglushkov.wordteacher.shared.features.articles.vm

import com.aglushkov.wordteacher.shared.general.item.BaseViewItem
import com.aglushkov.wordteacher.shared.model.BookSummary
import com.aglushkov.wordteacher.shared.model.ShortArticle

class BookViewItem(val book: BookSummary) : BaseViewItem<Long>(book.id, TYPE) {
    override fun equalsByContent(other: BaseViewItem<*>): Boolean =
        other is BookViewItem && book == other.book

    override fun equals(other: Any?): Boolean = other is BookViewItem && super.equals(other) && book == other.book
    override fun hashCode(): Int = 31 * super.hashCode() + book.hashCode()

    private companion object {
        const val TYPE = 201
    }
}

internal sealed interface ReadingListItem {
    val addedAt: Long
    val id: Long

    data class Article(val article: ShortArticle) : ReadingListItem {
        override val addedAt get() = article.date
        override val id get() = article.id
    }

    data class Book(val book: BookSummary) : ReadingListItem {
        override val addedAt get() = book.addedAt
        override val id get() = book.id
    }
}

internal fun mergeReadingList(articles: List<ShortArticle>, books: List<BookSummary>): List<ReadingListItem> =
    (articles.map(ReadingListItem::Article) + books.map(ReadingListItem::Book))
        .sortedWith(compareByDescending<ReadingListItem> { it.addedAt }
            .thenBy { it is ReadingListItem.Book }
            .thenByDescending { it.id })
