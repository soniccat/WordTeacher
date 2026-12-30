package com.aglushkov.wordteacher.shared.features.book

import com.aglushkov.wordteacher.shared.analytics.Analytics
import com.aglushkov.wordteacher.shared.features.BaseDecomposeComponent
import com.aglushkov.wordteacher.shared.features.definitions.vm.DefinitionsVM
import com.aglushkov.wordteacher.shared.general.TimeSource
import com.aglushkov.wordteacher.shared.model.nlp.NLPCore
import com.aglushkov.wordteacher.shared.repository.book.BookRepository
import com.aglushkov.wordteacher.shared.repository.dict.DictRepository
import com.arkivanov.decompose.ComponentContext

class BookReaderDecomposeComponent(
    componentContext: ComponentContext,
    bookId: Long,
    definitions: DefinitionsVM,
    repository: BookRepository,
    dictRepository: DictRepository,
    nlpCore: NLPCore,
    timeSource: TimeSource,
    analytics: Analytics,
) : BookReaderVM(bookId, definitions, repository, dictRepository, nlpCore, timeSource),
    ComponentContext by componentContext, BaseDecomposeComponent {
    override val componentName = "Screen_BookReader"

    init { baseInit(analytics) }
}
