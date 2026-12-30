package com.aglushkov.wordteacher.shared.features.articles.vm

import com.aglushkov.wordteacher.shared.features.article.vm.ArticleVM
import com.aglushkov.wordteacher.shared.general.resource.StringResourceWrapper

interface ArticlesRouter {
    fun openBook(bookId: Long)
    fun onReadingListError(text: StringResourceWrapper)
    fun openFindArticle()
    fun openArticle(state: ArticleVM.State)
}
