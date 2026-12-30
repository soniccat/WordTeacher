package com.aglushkov.wordteacher.shared.features.articles

import com.aglushkov.wordteacher.shared.analytics.Analytics
import com.aglushkov.wordteacher.shared.features.BaseDecomposeComponent
import com.aglushkov.wordteacher.shared.features.articles.vm.ArticlesVMImpl
import com.aglushkov.wordteacher.shared.general.IdGenerator
import com.aglushkov.wordteacher.shared.general.TimeSource
import com.aglushkov.wordteacher.shared.general.settings.SettingStore
import com.aglushkov.wordteacher.shared.repository.article.ArticlesRepository
import com.arkivanov.decompose.ComponentContext
import com.aglushkov.wordteacher.shared.repository.book.BookRepository

class ArticlesDecomposeComponent (
    componentContext: ComponentContext,
    articlesRepository: ArticlesRepository,
    idGenerator: IdGenerator,
    timeSource: TimeSource,
    analytics: Analytics,
    settingStore: SettingStore,
    bookRepository: BookRepository?,
) : ArticlesVMImpl(
    articlesRepository,
    idGenerator,
    timeSource,
    analytics,
    settingStore,
    bookRepository,
), ComponentContext by componentContext, BaseDecomposeComponent {
    override val componentName: String = "Screen_Articles"

    init {
        baseInit(analytics)
    }
}
