package com.aglushkov.wordteacher.shared.features.add_article.vm

import com.aglushkov.wordteacher.shared.analytics.AnalyticEvent
import com.aglushkov.wordteacher.shared.analytics.Analytics
import com.aglushkov.wordteacher.shared.events.*
import com.aglushkov.wordteacher.shared.general.*
import com.aglushkov.wordteacher.shared.general.article_parser.ArticleDraft
import com.aglushkov.wordteacher.shared.general.article_parser.ArticleParser
import com.aglushkov.wordteacher.shared.general.extensions.updateLoadedData
import com.aglushkov.wordteacher.shared.general.resource.loadResource
import com.aglushkov.wordteacher.shared.general.resource.Resource
import com.aglushkov.wordteacher.shared.general.resource.StringResourceWrapper
import com.aglushkov.wordteacher.shared.general.resource.isError
import com.aglushkov.wordteacher.shared.general.resource.isLoading
import com.aglushkov.wordteacher.shared.general.resource.onData
import com.aglushkov.wordteacher.shared.general.resource.onError
import com.aglushkov.wordteacher.shared.general.settings.HintType
import com.aglushkov.wordteacher.shared.general.settings.SettingStore
import com.aglushkov.wordteacher.shared.general.settings.isHintClosed
import com.aglushkov.wordteacher.shared.general.settings.setHintClosed
import com.aglushkov.wordteacher.shared.model.Article
import com.aglushkov.wordteacher.shared.repository.article.ArticlesRepository
import com.aglushkov.wordteacher.shared.repository.cardset.CardSetsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import wordteacher.shared.generated.resources.Res
import wordteacher.shared.generated.resources.add_article_error_empty_title
import wordteacher.shared.generated.resources.article_error
import wordteacher.shared.generated.resources.error_default

interface AddArticleRouter {
    fun onArticleCreated(createdArticleId: Long?)
    fun onError(text: StringResourceWrapper)
}

interface AddArticleVM: Clearable {
    var router: AddArticleRouter?
    val uiStateFlow: StateFlow<Resource<UIState>>
    val addingStateFlow: StateFlow<Resource<Article>>

    fun onClosed()
    fun createState(): State
    fun onTitleChanged(title: String)
    fun onTextChanged(text: String)
    fun onCancelPressed(): Job
    fun onTitleFocusChanged(hasFocus: Boolean)
    fun onCompletePressed()
    fun onNeedToCreateSetPressed()
    fun onTryAgainPressed()
    fun getErrorText(): StringResourceWrapper?
    fun onHintClicked(hintType: HintType)

    @Serializable
    data class State(
        val title: String? = null,
        val text: String? = null,
        val uri: String? = null,
        val needToCreateSet: Boolean = true,
        val showNeedToCreateCardSet: Boolean = true,
        val draft: ArticleDraft? = null,
        val html: String? = null,
    )

    data class UIState(
        val title: String,
        val titleError: StringResourceWrapper?,
        val draft: ArticleDraft,
        val needToCreateSet: Boolean,
        val showNeedToCreateCardSet: Boolean = true,
        val contentUri: String? = null,
        val canShowHint: Boolean = false
    ) {
        val text: String get() = draft.text

        val visibleHintType: HintType?
            get() {
                return if (canShowHint && title.isEmpty() && text.isEmpty()) {
                    HintType.AddArticle
                } else null
            }
    }
}

open class AddArticleVMImpl(
    restoredState: AddArticleVM.State,
    private val articlesRepository: ArticlesRepository,
    private val contentExtractors: Array<ArticleContentExtractor>,
    private val cardSetsRepository: CardSetsRepository,
    private val timeSource: TimeSource,
    private val analytics: Analytics,
    private val settingStore: SettingStore,
): ViewModel(), AddArticleVM {

    override var router: AddArticleRouter? = null

    private val state = restoredState
    override val uiStateFlow = MutableStateFlow<Resource<AddArticleVM.UIState>>(Resource.Uninitialized())
    override val addingStateFlow = MutableStateFlow<Resource<Article>>(Resource.Uninitialized())

    init {
        load()
        viewModelScope.launch {
            settingStore.prefs.collect {
                uiStateFlow.update {
                    it.mapLoadedData {
                        it.copy(
                            canShowHint = !settingStore.isHintClosed(HintType.AddArticle)
                        )
                    }
                }
            }
        }
    }

    private fun load() {
        val dataFromState = AddArticleVM.UIState(
            title = state.title.orEmpty(),
            titleError = null,
            draft = state.draft ?: ArticleDraft(state.text.orEmpty()),
            needToCreateSet = state.needToCreateSet,
            showNeedToCreateCardSet = state.showNeedToCreateCardSet,
            contentUri = state.uri,
            canShowHint = !settingStore.isHintClosed(HintType.AddArticle),
        )
        val html = state.html
        val uri = state.uri
        when {
            state.draft != null -> uiStateFlow.update { it.toLoaded(dataFromState) }
            html != null -> viewModelScope.launch {
                loadResource(loader = {
                    withContext(Dispatchers.Default) {
                        val context = currentCoroutineContext()
                        val draft = ArticleParser().parseFragment(html, checkCancelled = context::ensureActive)
                        dataFromState.copy(draft = draft)
                    }
                }).collect(uiStateFlow)
            }
            uri != null && state.text.isNullOrEmpty() -> extractContent(uri, dataFromState)
            else -> uiStateFlow.update { it.toLoaded(dataFromState) }
        }
    }

    override fun onClosed() {
        router?.onArticleCreated(null)
    }

    override fun createState(): AddArticleVM.State {
        val data = uiStateFlow.value.data() ?: return state
        return state.copy(
            title = data.title,
            text = null,
            draft = data.draft,
            html = null,
            needToCreateSet = data.needToCreateSet,
        )
    }

    private fun extractContent(uri: String, dataFromState: AddArticleVM.UIState) {
        viewModelScope.launch {
            uiStateFlow.update { it.toLoading() }
            val extractor = contentExtractors.firstOrNull { it.canExtract(uri) } ?: run {
                uiStateFlow.update { it.toLoaded(dataFromState) }
                return@launch
            }
            extractor.extract(uri).collect { result ->
                uiStateFlow.value = result.mapLoadedData {
                    dataFromState.copy(
                        title = state.title ?: it.title.orEmpty(),
                        draft = it.draft,
                    )
                }
            }
        }
    }

    override fun onTryAgainPressed() {
        load()
    }

    override fun onTitleChanged(title: String) {
        uiStateFlow.updateLoadedData { it.copy(title = title) }
        updateTitleErrorFlow()
    }

    override fun onTextChanged(text: String) {
        uiStateFlow.updateLoadedData { it.copy(draft = it.draft.withText(text)) }
    }

    override fun onCancelPressed() = viewModelScope.launch {
        router?.onArticleCreated(null)
    }

    override fun onTitleFocusChanged(hasFocus: Boolean) {
        if (!hasFocus) {
            updateTitleErrorFlow()
        }
    }

    override fun onCompletePressed() {
        if (addingStateFlow.value.isLoading()) {
            // TODO: support cancellation
            return
        }

        updateTitleErrorFlow()
        uiStateFlow.value.data()?.let { data ->
            viewModelScope.launch {
                if (data.titleError == null) {
                    addingStateFlow.update {
                        it.toLoading()
                    }
                    if (data.needToCreateSet) {
                        createCardSet(data.contentUri)
                    }

                    articlesRepository.createArticle(data.title, data.draft, data.contentUri).collect(addingStateFlow)

                    addingStateFlow.value.onData { article ->
                        analytics.send(
                            AnalyticEvent.createActionEvent(
                                "AddArticleVM.AddArticle",
                                mapOf("id" to article.name, "uri" to state.uri, "createSet" to state.needToCreateSet))
                        )
                        router?.onArticleCreated(article.id)
                    }

                    addingStateFlow.value.onError { e ->
                        Logger.exception("AddArticleVM.createArticle", e, TAG)
                        val errorText = e.message?.let {
                            StringResourceWrapper.Raw(it)
                        } ?: StringResourceWrapper.String(Res.string.error_default)

                        router?.onError(errorText)
                    }
                }
            }
        }
    }

    override fun onNeedToCreateSetPressed() {
        uiStateFlow.updateLoadedData { it.copy(needToCreateSet = !it.needToCreateSet) }
    }

    private suspend fun createCardSet(contentUri: String?) {
        uiStateFlow.value.data()?.let { data ->
            cardSetsRepository.createCardSet(
                data.title,
                timeSource.timeInMilliseconds(),
                contentUri
            )
        }
    }

    private fun updateTitleErrorFlow() {
        val data = uiStateFlow.value.data()
        if (data != null && data.title.isBlank()) {
            uiStateFlow.updateLoadedData { it.copy(titleError = StringResourceWrapper.String(Res.string.add_article_error_empty_title)) }
        } else {
            uiStateFlow.updateLoadedData { it.copy(titleError = null) }
        }
    }

    override fun getErrorText(): StringResourceWrapper? {
        return StringResourceWrapper.String(Res.string.article_error)
    }

    override fun onHintClicked(hintType: HintType) {
        analytics.send(AnalyticEvent.createActionEvent("Hint_" + hintType.name))
        settingStore.setHintClosed(hintType)
    }
}

private const val TAG = "AddArticleVM"