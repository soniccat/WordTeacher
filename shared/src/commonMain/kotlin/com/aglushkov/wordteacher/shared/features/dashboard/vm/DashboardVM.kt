package com.aglushkov.wordteacher.shared.features.dashboard.vm

import androidx.datastore.preferences.core.Preferences
import com.aglushkov.wordteacher.shared.analytics.AnalyticEvent
import com.aglushkov.wordteacher.shared.analytics.Analytics
import com.aglushkov.wordteacher.shared.features.article.vm.ArticleVM
import com.aglushkov.wordteacher.shared.features.articles.vm.ArticleViewItem
import com.aglushkov.wordteacher.shared.features.cardset.vm.CardSetVM
import com.aglushkov.wordteacher.shared.features.cardsets.vm.CardSetViewItem
import com.aglushkov.wordteacher.shared.features.cardsets.vm.CardSetsVM
import com.aglushkov.wordteacher.shared.features.cardsets.vm.RemoteCardSetViewItem
import com.aglushkov.wordteacher.shared.features.cardsets.vm.SectionPartType
import com.aglushkov.wordteacher.shared.features.definitions.vm.WordLoadingViewItem
import com.aglushkov.wordteacher.shared.features.learning.vm.LearningVM
import com.aglushkov.wordteacher.shared.features.settings.vm.SettingsViewTitleItem
import com.aglushkov.wordteacher.shared.general.Clearable
import com.aglushkov.wordteacher.shared.general.IdGenerator
import com.aglushkov.wordteacher.shared.general.TimeSource
import com.aglushkov.wordteacher.shared.general.ViewModel
import com.aglushkov.wordteacher.shared.general.WebLinkOpener
import com.aglushkov.wordteacher.shared.general.extensions.combine7
import com.aglushkov.wordteacher.shared.general.extensions.collectUntilDone
import com.aglushkov.wordteacher.shared.general.item.BaseViewItem
import com.aglushkov.wordteacher.shared.general.item.generateViewItemIds
import com.aglushkov.wordteacher.shared.general.resource.Resource
import com.aglushkov.wordteacher.shared.general.resource.StringResourceWrapper
import com.aglushkov.wordteacher.shared.general.resource.isLoaded
import com.aglushkov.wordteacher.shared.general.resource.isLoadedOrError
import com.aglushkov.wordteacher.shared.general.resource.isLoading
import com.aglushkov.wordteacher.shared.general.resource.on
import com.aglushkov.wordteacher.shared.general.settings.HintType
import com.aglushkov.wordteacher.shared.general.settings.SettingStore
import com.aglushkov.wordteacher.shared.general.settings.isHintClosed
import com.aglushkov.wordteacher.shared.general.settings.setHintClosed
import com.aglushkov.wordteacher.shared.model.ShortArticle
import com.aglushkov.wordteacher.shared.model.ShortCardSet
import com.aglushkov.wordteacher.shared.model.toCardSetTag
import com.aglushkov.wordteacher.shared.repository.article.ArticlesRepository
import com.aglushkov.wordteacher.shared.repository.cardset.CardSetsRepository
import com.aglushkov.wordteacher.shared.repository.dashboard.DashboardRepository
import com.aglushkov.wordteacher.shared.repository.dashboard.ReadCardSetRepository
import com.aglushkov.wordteacher.shared.repository.dashboard.ReadHeadlineRepository
import com.aglushkov.wordteacher.shared.service.SpaceDashboardResponse
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.serialization.Serializable
import wordteacher.shared.generated.resources.Res
import org.jetbrains.compose.resources.StringResource
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import wordteacher.shared.generated.resources.dashboard_cardsets_title
import wordteacher.shared.generated.resources.dashboard_headline_title
import wordteacher.shared.generated.resources.dashboard_reading_articles
import wordteacher.shared.generated.resources.dashboard_ready_to_learn_cardsets_title
import wordteacher.shared.generated.resources.error_default_loading_error
import wordteacher.shared.generated.resources.error_try_again
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

interface DashboardVM: Clearable {
    var router: Router?
    val viewItems: StateFlow<Resource<List<BaseViewItem<*>>>>
    val isDataLoaded: StateFlow<Boolean>

    fun onStart()
    fun onResume()
    fun onHeadlineCategoryChanged(index: Int)
    fun onHeadlineClicked(item: DashboardHeadlineViewItem)
    fun onAddHeadlineClicked(item: DashboardHeadlineViewItem)
    fun onCardSetTagChanged(index: Int)
    fun onCardSetClicked(item: CardSetViewItem)
    fun onCardSetStartLearningClicked(item: CardSetViewItem)
    fun onArticleClicked(item: ArticleViewItem)
    fun onRemoteCardSetClicked(item: RemoteCardSetViewItem)
    fun getErrorText(res: Resource<List<BaseViewItem<*>>>): StringResourceWrapper?
    fun onExpandClicked(item: DashboardExpandViewItem)
    fun onLinkClicked(link: String)
    fun onDashboardTryAgainClicked()
    fun onHintClicked(hintType: HintType)
    fun onOpenCardSetsClicked(tagIndex: Int, name: String)

    interface Router {
        fun openAddArticle(url: String?, showNeedToCreateCardSet: Boolean)
        fun openCardSet(state: CardSetVM.State)
        fun openArticle(state: ArticleVM.State)
        fun openLearning(state: LearningVM.State)
        fun openCardSets(state: CardSetsVM.State)
    }

    @Serializable
    data class State (
        val selectedCategoryIndex: Int = 0,
        val isHeadlineBlockExpanded: Boolean = false,
        val isCardSetBlockExpanded: Boolean = false,
        val selectedCardSetTagIndex: Int = 0,
    )
}

open class DashboardVMIMpl(
    restoredState: DashboardVM.State,
    private val dashboardRepository: DashboardRepository,
    private val cardSetsRepository: CardSetsRepository,
    private val articlesRepository: ArticlesRepository,
    private val readHeadlineRepository: ReadHeadlineRepository,
    private val readCardSetRepository: ReadCardSetRepository,
    private val webLinkOpener: WebLinkOpener,
    private val idGenerator: IdGenerator,
    private val timeSource: TimeSource,
    private val analytics: Analytics,
    private val settingStore: SettingStore,
): ViewModel(), DashboardVM {
    override var router: DashboardVM.Router? = null
    private val stateFlow = MutableStateFlow<DashboardVM.State>(restoredState)
    val state: DashboardVM.State
        get() = stateFlow.value

    override val viewItems = combine7(
        stateFlow,
        dashboardRepository.stateFlow,
        cardSetsRepository.cardSets,
        articlesRepository.shortArticles,
        readHeadlineRepository.stateFlow.map { it.data().orEmpty() },
        readCardSetRepository.stateFlow.map { it.data().orEmpty() },
        settingStore.prefs,
        ::buildViewItems,
    ).stateIn(viewModelScope, SharingStarted.WhileSubscribed(), Resource.Loading())

    override val isDataLoaded: StateFlow<Boolean> =
        viewItems.map { it.isLoaded() && it.data()?.lastOrNull() !is WordLoadingViewItem }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(), false)

    init {
        loadDashboard()
    }

    override fun onStart() {
        viewModelScope.launch {
            dashboardRepository.reloadIfNeeded()
        }
    }

    override fun onResume() {
        viewModelScope.launch {
            dashboardRepository.reloadIfNeeded()
        }
    }

    private fun loadDashboard() {
        viewModelScope.launch {
            dashboardRepository.load(Unit).collectUntilDone()
        }
    }

    override fun onHeadlineCategoryChanged(index: Int) {
        analytics.send(AnalyticEvent.createActionEvent("Dashboard.onHeadlineCategoryChanged"))
        stateFlow.update { it.copy(selectedCategoryIndex = index) }
    }

    override fun onHeadlineClicked(item: DashboardHeadlineViewItem) {
        analytics.send(AnalyticEvent.createActionEvent("Dashboard.onHeadlineClicked"))
        readHeadlineRepository.put(item.link)
        webLinkOpener.open(item.link)
    }

    override fun onAddHeadlineClicked(item: DashboardHeadlineViewItem) {
        analytics.send(AnalyticEvent.createActionEvent("Dashboard.onAddHeadlineClicked"))
        readHeadlineRepository.put(item.link)
        router?.openAddArticle(item.link, true)
    }

    override fun onCardSetTagChanged(index: Int) {
        analytics.send(AnalyticEvent.createActionEvent("Dashboard.onCardSetTagChanged"))
        stateFlow.update { it.copy(selectedCardSetTagIndex = index) }
    }

    override fun onCardSetClicked(item: CardSetViewItem) {
        analytics.send(AnalyticEvent.createActionEvent("Dashboard.onCardSetClicked"))
        router?.openCardSet(CardSetVM.State.LocalCardSet(item.cardSetId))
    }

    override fun onOpenCardSetsClicked(tagIndex: Int, name: String) {
        analytics.send(AnalyticEvent.createActionEvent("Dashboard.onOpenCardSetsClicked"))
        router?.openCardSets(
            CardSetsVM.State(
                searchQuery = if(tagIndex == 0) {
                    null
                } else {
                    name.toCardSetTag()
                },
                needShowCardSetTags = true,
            )
        )
    }

    override fun onCardSetStartLearningClicked(item: CardSetViewItem) {
        analytics.send(AnalyticEvent.createActionEvent("Dashboard.onCardSetStartLearningClicked"))
        router?.openLearning(LearningVM.State(cardSetId = item.cardSetId))
    }

    override fun onArticleClicked(item: ArticleViewItem) {
        analytics.send(AnalyticEvent.createActionEvent("Dashboard.onArticleClicked"))
        router?.openArticle(ArticleVM.State(item.articleId))
    }

    override fun onRemoteCardSetClicked(item: RemoteCardSetViewItem) {
        analytics.send(AnalyticEvent.createActionEvent("Dashboard.onRemoteCardSetClicked"))
        readCardSetRepository.put(item.remoteCardSetId)
        router?.openCardSet(CardSetVM.State.RemoteCardSet(item.remoteCardSetId))
    }

    override fun getErrorText(res: Resource<List<BaseViewItem<*>>>): StringResourceWrapper? {
        return StringResourceWrapper.String(Res.string.error_default_loading_error)
    }

    override fun onExpandClicked(item: DashboardExpandViewItem) {
        when (item.firstItem()) {
            DashboardExpandViewItem.ExpandType.CardSets ->
                analytics.send(AnalyticEvent.createActionEvent("Dashboard.onCardSetExpandClicked"))
            DashboardExpandViewItem.ExpandType.Headline ->
                analytics.send(AnalyticEvent.createActionEvent("Dashboard.onHeadlineExpandClicked"))
        }

        stateFlow.update {
            it.copy(
                isHeadlineBlockExpanded = if (item.firstItem() == DashboardExpandViewItem.ExpandType.Headline) {
                    !it.isHeadlineBlockExpanded
                } else {
                    it.isHeadlineBlockExpanded
                },
                isCardSetBlockExpanded = if (item.firstItem() == DashboardExpandViewItem.ExpandType.CardSets) {
                    !it.isCardSetBlockExpanded
                } else {
                    it.isCardSetBlockExpanded
                },
            )
        }
    }

    override fun onLinkClicked(link: String) {
        analytics.send(AnalyticEvent.createActionEvent("Dashboard.onLinkClicked"))
        webLinkOpener.open(link)
    }

    override fun onDashboardTryAgainClicked() {
        analytics.send(AnalyticEvent.createActionEvent("Dashboard.onDashboardTryAgainClicked"))
        loadDashboard()
    }

    override fun onHintClicked(hintType: HintType) {
        analytics.send(AnalyticEvent.createActionEvent("Hint_" + hintType.name))
        settingStore.setHintClosed(hintType)
    }

    private fun buildViewItems(
        state: DashboardVM.State,
        dashboardRes: Resource<SpaceDashboardResponse>,
        cardSetsRes: Resource<List<ShortCardSet>>,
        articlesRes: Resource<List<ShortArticle>>,
        readHeadlineRepository: Set<String>,
        readCardSetRepository: Set<String>,
        prefs: Preferences,
    ): Resource<List<BaseViewItem<*>>> {
        if (!cardSetsRes.isLoadedOrError()) {
            return Resource.Loading()
        }

        if (!articlesRes.isLoadedOrError()) {
            return Resource.Loading()
        }

        val resultList = mutableListOf<BaseViewItem<*>>()

        if (!prefs.isHintClosed(HintType.Introduction)) {
            resultList.add(HintViewItem(HintType.Introduction))
        }

        val wereInitialHintsClosed = prefs.isHintClosed(HintType.DashboardArticles) &&
                prefs.isHintClosed(HintType.DashboardCardSets)

        // ready to learn card sets
        cardSetsRes.data()?.filter {
                it.terms.isNotEmpty() && it.readyToLearnProgress < 1.0
            }?.sortedByDescending { it.modificationDate }
            ?.take(3)
            ?.takeIf { it.isNotEmpty() }
            ?.let { cardSets ->
                resultList.add(
                    SettingsViewTitleItem(
                        StringResourceWrapper.String(Res.string.dashboard_ready_to_learn_cardsets_title),
                        SectionPartType.SectionPartTop,
                        isPrimary = true,
                    )
                )
                val needCardSetHint = wereInitialHintsClosed && !prefs.isHintClosed(HintType.DashboardUsersCardSets)
                if (needCardSetHint) {
                    resultList.add(HintViewItem(HintType.DashboardUsersCardSets, SectionPartType.SectionPartMiddle, true))
                }
                cardSets.onEachIndexed { index, cardSet ->
                    resultList.add(
                        cardSetViewItem(
                            cardSet,
                            if (index == cardSets.lastIndex) {
                                SectionPartType.SectionPartBottom
                            } else {
                                SectionPartType.SectionPartMiddle
                            },
                            withTopDivider = index != 0 || !needCardSetHint
                        )
                    )
                }
            }

        // recently started articles
        if (cardSetsRes.isLoadedOrError()) {
            articlesRes.data()?.filter {
                !it.isRead
            }?.sortedByDescending { it.date }
                ?.take(3)
                ?.takeIf { it.isNotEmpty() }
                ?.let { articles ->
                    resultList.add(
                        SettingsViewTitleItem(
                            StringResourceWrapper.String(Res.string.dashboard_reading_articles),
                            sectionPartType = SectionPartType.SectionPartTop,
                            withShadow = true,
                        )
                    )
                    val needArticleHint = wereInitialHintsClosed && !prefs.isHintClosed(HintType.DashboardUsersArticles)
                    if (needArticleHint) {
                        resultList.add(
                            HintViewItem(
                                HintType.DashboardUsersArticles,
                                SectionPartType.SectionPartMiddle
                            )
                        )
                    }
                    articles.onEachIndexed { index, article ->
                        resultList.add(
                            ArticleViewItem(
                                article.id,
                                article.name,
                                timeSource.stringDate(article.date),
                                article.isRead,
                                sectionPartType = if (index == articles.lastIndex) {
                                    SectionPartType.SectionPartBottom
                                } else {
                                    SectionPartType.SectionPartMiddle
                                },
                                withTopDivider = index != 0 || !needArticleHint,
                                withShadow = true,
                            )
                        )
                    }
                }
        }

        // dashboard content
        dashboardRes.on(
            data = {
                if (cardSetsRes.isLoading() || articlesRes.isLoading()) {
                    return@on
                }

                it.headlineBlock.categories.getOrNull(state.selectedCategoryIndex)?.let { selectedCategory ->
                    resultList.add(
                        SettingsViewTitleItem(
                            StringResourceWrapper.String(Res.string.dashboard_headline_title)
                        )
                    )
                    if (!prefs.isHintClosed(HintType.DashboardArticles)) {
                        resultList.add(HintViewItem(HintType.DashboardArticles))
                    }
                    resultList.add(
                        DashboardCategoriesViewItem(
                            categories = it.headlineBlock.categories.map { it.categoryName },
                            selectedIndex = state.selectedCategoryIndex,
                        )
                    )

                    val resultHeadlines = if (state.isHeadlineBlockExpanded) {
                        selectedCategory.headlines
                    } else {
                        selectedCategory.headlines.take(3)
                    }
                    resultHeadlines.onEach { headline ->
                        resultList.add(
                            DashboardHeadlineViewItem(
                                id = headline.id,
                                title = headline.title,
                                description = headline.description,
                                sourceName = headline.sourceName,
                                sourceCategory = headline.sourceCategory,
                                date = headline.date,
                                link = headline.link,
                                isRead = readHeadlineRepository.contains(headline.link)
                            )
                        )
                    }
                    resultList.add(
                        DashboardExpandViewItem(
                            expandType = DashboardExpandViewItem.ExpandType.Headline,
                            isExpanded = state.isHeadlineBlockExpanded,
                        )
                    )
                }

                if (it.newCardSetBlock.cardSets.isNotEmpty()) {
                    resultList.add(
                        SettingsViewTitleItem(
                            StringResourceWrapper.String(Res.string.dashboard_cardsets_title)
                        )
                    )
                    if (!prefs.isHintClosed(HintType.DashboardCardSets)) {
                        resultList.add(HintViewItem(HintType.DashboardCardSets))
                    }

                    val tagNames = listOf("All") + it.tagWithCardSetsBlock.tagWithCardSets.map { it.tag.name }
                    resultList.add(
                        DashboardCardSetTagsViewItem(
                            tags = tagNames,
                            selectedIndex = state.selectedCardSetTagIndex,
                        )
                    )

                    val selectedCardSets = if (state.selectedCardSetTagIndex == 0) {
                        it.newCardSetBlock.cardSets
                    } else {
                        it.tagWithCardSetsBlock.tagWithCardSets[state.selectedCardSetTagIndex-1].cardSets
                    }
                    val selectedCardSetTotalCount = if (state.selectedCardSetTagIndex == 0) {
                        Int.MAX_VALUE
                    } else {
                        it.tagWithCardSetsBlock.tagWithCardSets[state.selectedCardSetTagIndex-1].tag.count
                    }

                    val collapsedCardSetCount = 3
                    val resultCardSets = if (state.isCardSetBlockExpanded) {
                        selectedCardSets
                    } else {
                        selectedCardSets.take(collapsedCardSetCount)
                    }
                    resultCardSets.onEach { cardSet ->
                        resultList.add(
                            RemoteCardSetViewItem(
                                cardSet.remoteId,
                                cardSet.name,
                                cardSet.terms,
                                false,
                                isRead = readCardSetRepository.contains(cardSet.remoteId)
                            )
                        )
                    }

                    if (collapsedCardSetCount < selectedCardSetTotalCount) {
                        resultList.add(
                            if (state.isCardSetBlockExpanded) {
                                DashboardOpenCardSetsItem(
                                    state.selectedCardSetTagIndex,
                                    tagNames[state.selectedCardSetTagIndex]
                                )
                            } else {
                                DashboardExpandViewItem(
                                    expandType = DashboardExpandViewItem.ExpandType.CardSets,
                                    isExpanded = state.isCardSetBlockExpanded,
                                )
                            }
                        )
                    }
                }
            },
            loading = {
                if (resultList.isNotEmpty()) {
                    resultList.add(WordLoadingViewItem())
                }
            },
            error = {
                resultList.add(DashboardTryAgainViewItem(
                    errorText = StringResourceWrapper.String(Res.string.error_default_loading_error),
                    tryAgainActionText = StringResourceWrapper.String(Res.string.error_try_again),
                ))
            }
        )

        if (resultList.isEmpty()) {
            return Resource.Loading()
        }

        generateIds(resultList)
        return Resource.Loaded(resultList)
    }

    private fun cardSetViewItem(
        shortCardSet: ShortCardSet,
        sectionPartType: SectionPartType,
        withTopDivider: Boolean,
    ): CardSetViewItem {
        return CardSetViewItem(
            shortCardSet.id,
            shortCardSet.name,
            timeSource.stringDate(shortCardSet.creationDate),
            shortCardSet.readyToLearnProgress,
            shortCardSet.totalProgress,
            shortCardSet.terms,
            sectionPartType = sectionPartType,
            withTopDivider = withTopDivider,
        )
    }

    private fun generateIds(items: MutableList<BaseViewItem<*>>) {
        generateViewItemIds(items, viewItems.value.data().orEmpty(), idGenerator)
    }
}
