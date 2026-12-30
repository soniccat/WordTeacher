package com.aglushkov.wordteacher.shared.features.articles.vm

import androidx.datastore.preferences.core.Preferences
import com.aglushkov.wordteacher.shared.analytics.AnalyticEvent
import com.aglushkov.wordteacher.shared.analytics.Analytics
import com.aglushkov.wordteacher.shared.features.article.vm.ArticleVM
import com.aglushkov.wordteacher.shared.features.dashboard.vm.HintViewItem
import com.aglushkov.wordteacher.shared.features.definitions.vm.DefinitionsVM
import com.aglushkov.wordteacher.shared.general.IdGenerator
import wordteacher.shared.generated.resources.Res
import com.aglushkov.wordteacher.shared.general.TimeSource
import com.aglushkov.wordteacher.shared.general.ViewModel
import com.aglushkov.wordteacher.shared.general.item.BaseViewItem
import com.aglushkov.wordteacher.shared.general.item.generateViewItemIds
import com.aglushkov.wordteacher.shared.general.resource.isLoaded
import com.aglushkov.wordteacher.shared.general.resource.Resource
import com.aglushkov.wordteacher.shared.general.resource.StringResourceWrapper
import com.aglushkov.wordteacher.shared.general.settings.HintType
import com.aglushkov.wordteacher.shared.general.settings.SettingStore
import com.aglushkov.wordteacher.shared.general.settings.isHintClosed
import com.aglushkov.wordteacher.shared.general.settings.setHintClosed
import com.aglushkov.wordteacher.shared.model.BookSummary
import com.aglushkov.wordteacher.shared.repository.article.ArticlesRepository
import com.aglushkov.wordteacher.shared.repository.book.BookRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import wordteacher.shared.generated.resources.articles_error
import wordteacher.shared.generated.resources.error_default

interface ArticlesVM {
    var router: ArticlesRouter?
    val articles: StateFlow<Resource<List<BaseViewItem<*>>>>

    fun onCreateTextArticleClicked()
    fun onArticleClicked(item: ArticleViewItem)
    fun onArticleRemoved(item: ArticleViewItem)
    fun onBookClicked(item: BookViewItem) {}
    fun onBookRemoved(item: BookViewItem) {}

    fun getErrorText(res: Resource<List<BaseViewItem<*>>>): StringResourceWrapper?
    fun onTryAgainClicked()
    fun onHintClicked(hintType: HintType)

    @Serializable
    class State {
    }
}

open class ArticlesVMImpl(
    val articlesRepository: ArticlesRepository,
    private val idGenerator: IdGenerator,
    private val timeSource: TimeSource,
    private val analytics: Analytics,
    private val settingStore: SettingStore,
    private val bookRepository: BookRepository? = null,
): ViewModel(), ArticlesVM {
    override var router: ArticlesRouter? = null

    private val retryBooks = MutableStateFlow(0)
    private val articleRows = articlesRepository.shortArticles.retainRows()
    private val bookRows = retryBooks.flatMapLatest {
        bookRepository?.summaries ?: flowOf(Resource.Loaded(emptyList<BookSummary>()))
    }.retainRows()

    private fun <T> Flow<Resource<List<T>>>.retainRows(): StateFlow<Resource<List<T>>> =
        runningFold<Resource<List<T>>, Resource<List<T>>>(Resource.Uninitialized()) { last, next ->
            next.copyWith(next.data() ?: last.data())
        }.stateIn(viewModelScope, SharingStarted.Lazily, Resource.Uninitialized())

    override val articles = combine(articleRows, bookRows, settingStore.prefs) { articles, books, prefs ->
        val rows = mergeReadingList(articles.data().orEmpty(), books.data().orEmpty())
        val items = buildViewItems(rows, prefs)
        val error = articles.throwable() ?: books.throwable()
        when {
            error != null -> Resource.Error(error, articles.canTryAgain() || books.canTryAgain(), items)
            articles.isLoaded() && books.isLoaded() -> Resource.Loaded(items)
            else -> Resource.Loading(items)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(), Resource.Uninitialized())

    override fun onCreateTextArticleClicked() {
        analytics.send(AnalyticEvent.createActionEvent("Articles.createTextArticleClicked"))
        router?.openFindArticle()
    }

    override fun onArticleClicked(item: ArticleViewItem) {
        router?.openArticle(ArticleVM.State(item.articleId))
    }

    override fun onArticleRemoved(item: ArticleViewItem) {
        analytics.send(AnalyticEvent.createActionEvent("Articles.articleRemoved"))
        remove { articlesRepository.removeArticle(item.articleId) }
    }

    override fun onBookClicked(item: BookViewItem) {
        router?.openBook(item.book.id)
    }

    override fun onBookRemoved(item: BookViewItem) {
        remove { bookRepository?.delete(item.book.id) }
    }

    private fun remove(action: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                action()
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                router?.onReadingListError(StringResourceWrapper.String(Res.string.error_default))
            }
        }
    }

    private fun buildViewItems(rows: List<ReadingListItem>, prefs: Preferences): List<BaseViewItem<*>> {
        val items = mutableListOf<BaseViewItem<*>>()
        if (!prefs.isHintClosed(HintType.Articles)) {
            items.add(HintViewItem(HintType.Articles))
        }
        for (row in rows) {
            items.add(when (row) {
                is ReadingListItem.Article -> row.article.let {
                    ArticleViewItem(it.id, it.name, timeSource.stringDate(it.date), it.isRead)
                }
                is ReadingListItem.Book -> BookViewItem(row.book)
            })
        }
        generateIds(items)
        return items
    }

    private fun generateIds(items: MutableList<BaseViewItem<*>>) {
        generateViewItemIds(items, articles.value.data().orEmpty(), idGenerator)
    }

    override fun getErrorText(res: Resource<List<BaseViewItem<*>>>): StringResourceWrapper? {
        return StringResourceWrapper.String(Res.string.articles_error)
    }

    override fun onTryAgainClicked() {
        analytics.send(AnalyticEvent.createActionEvent("Articles.onTryAgainClicked"))
        retryBooks.update { it + 1 }
    }

    override fun onHintClicked(hintType: HintType) {
        analytics.send(AnalyticEvent.createActionEvent("Hint_" + hintType.name))
        settingStore.setHintClosed(hintType)
    }
}
