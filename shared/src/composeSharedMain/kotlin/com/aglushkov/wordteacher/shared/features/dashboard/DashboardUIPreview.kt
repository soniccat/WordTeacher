package com.aglushkov.wordteacher.shared.features.dashboard

import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.aglushkov.wordteacher.shared.compose.ComposeAppTheme
import com.aglushkov.wordteacher.shared.features.articles.vm.ArticleViewItem
import com.aglushkov.wordteacher.shared.features.cardsets.vm.CardSetViewItem
import com.aglushkov.wordteacher.shared.features.cardsets.vm.RemoteCardSetViewItem
import com.aglushkov.wordteacher.shared.features.cardsets.vm.SectionPartType
import com.aglushkov.wordteacher.shared.features.dashboard.vm.DashboardExpandViewItem
import com.aglushkov.wordteacher.shared.features.dashboard.vm.DashboardHeadlineViewItem
import com.aglushkov.wordteacher.shared.features.dashboard.vm.DashboardVM
import com.aglushkov.wordteacher.shared.features.dashboard.vm.HintViewItem
import com.aglushkov.wordteacher.shared.features.settings.vm.SettingsViewTitleItem
import com.aglushkov.wordteacher.shared.general.IdGenerator
import com.aglushkov.wordteacher.shared.general.TimeSourceImpl
import com.aglushkov.wordteacher.shared.general.item.BaseViewItem
import com.aglushkov.wordteacher.shared.general.item.generateIds
import com.aglushkov.wordteacher.shared.general.resource.Resource
import com.aglushkov.wordteacher.shared.general.resource.StringResourceWrapper
import com.aglushkov.wordteacher.shared.general.settings.HintType
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.jetbrains.compose.resources.StringResource
import wordteacher.shared.generated.resources.Res
import wordteacher.shared.generated.resources.dashboard_headline_title
import wordteacher.shared.generated.resources.dashboard_reading_articles
import wordteacher.shared.generated.resources.dashboard_ready_to_learn_cardsets_title
import java.time.Instant
import kotlin.time.Clock
import kotlin.time.TestTimeSource

@Preview(
    widthDp = 360,
    heightDp = 1000
)
@Composable
fun dashboardUIPreview() {
    ComposeAppTheme {
        DashboardUI(
            DashboardVMPreview()
        )
    }
}

private class DashboardVMPreview: DashboardVM {
    override var router: DashboardVM.Router? = null
    override val viewItems: StateFlow<Resource<List<BaseViewItem<*>>>> = MutableStateFlow(
        Resource.Loaded(
            listOf<BaseViewItem<*>>(
                HintViewItem(HintType.Introduction),
                SettingsViewTitleItem(
                    StringResourceWrapper.String(Res.string.dashboard_ready_to_learn_cardsets_title),
                    SectionPartType.SectionPartTop,
                    isPrimary = true,
                ),
                HintViewItem(
                    HintType.DashboardUsersCardSets,
                    sectionPartType = SectionPartType.SectionPartMiddle,
                    isPrimary = true,
                ),
                CardSetViewItem(
                    1,
                    "Card set1",
                    TimeSourceImpl().stringDate(Clock.System.now()),
                    0.8f,
                    0.5f,
                    listOf("word1", "word2"),
                    sectionPartType = SectionPartType.SectionPartMiddle,
                    withTopDivider = false,
                ),
                CardSetViewItem(
                    1,
                    "Card set2",
                    TimeSourceImpl().stringDate(Clock.System.now()),
                    0.5f,
                    0.1f,
                    listOf("word3", "word4"),
                    sectionPartType = SectionPartType.SectionPartBottom
                ),
                SettingsViewTitleItem(
                    StringResourceWrapper.String(Res.string.dashboard_reading_articles),
                    SectionPartType.SectionPartTop,
                    withShadow = true,
                ),
                HintViewItem(HintType.DashboardUsersArticles, SectionPartType.SectionPartMiddle),
                ArticleViewItem(
                    0,
                    "Article 1",
                    TimeSourceImpl().stringDate(Clock.System.now()),
                    false,
                    SectionPartType.SectionPartMiddle,
                    withTopDivider = false,
                    withShadow = true,
                ),
                ArticleViewItem(
                    2,
                    "Article 2",
                    TimeSourceImpl().stringDate(Clock.System.now()),
                    false,
                    SectionPartType.SectionPartBottom,
                    withShadow = true,
                ),
                SettingsViewTitleItem(
                    StringResourceWrapper.String(Res.string.dashboard_headline_title)
                ),
                HintViewItem(HintType.DashboardArticles),

            ).generateIds(emptyList(), IdGenerator())
        )
    )
    override val isDataLoaded: StateFlow<Boolean> = MutableStateFlow(true)

    override fun onStart() {}
    override fun onResume() {}
    override fun onHeadlineCategoryChanged(index: Int) {}
    override fun onHeadlineClicked(item: DashboardHeadlineViewItem) {}
    override fun onAddHeadlineClicked(item: DashboardHeadlineViewItem) {}
    override fun onCardSetTagChanged(index: Int) {}
    override fun onCardSetClicked(item: CardSetViewItem) {}

    override fun onCardSetStartLearningClicked(item: CardSetViewItem) {}

    override fun onArticleClicked(item: ArticleViewItem) {}

    override fun onRemoteCardSetClicked(item: RemoteCardSetViewItem) {}

    override fun getErrorText(res: Resource<List<BaseViewItem<*>>>): StringResourceWrapper? {
        return null
    }

    override fun onExpandClicked(item: DashboardExpandViewItem) {
    }

    override fun onLinkClicked(link: String) {
    }

    override fun onDashboardTryAgainClicked() {
    }

    override fun onHintClicked(hintType: HintType) {
    }

    override fun onOpenCardSetsClicked(tagIndex: Int, name: String) {
    }

    override fun onCleared() {
    }
}