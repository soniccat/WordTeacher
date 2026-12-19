package com.aglushkov.wordteacher.shared.features.dashboard.vm

import com.aglushkov.wordteacher.shared.features.cardsets.vm.RemoteCardSetViewItem
import com.aglushkov.wordteacher.shared.features.cardsets.vm.SectionPartType
import com.aglushkov.wordteacher.shared.general.HtmlString
import com.aglushkov.wordteacher.shared.general.item.BaseViewItem
import com.aglushkov.wordteacher.shared.general.resource.StringResourceWrapper
import com.aglushkov.wordteacher.shared.general.settings.HintType


import org.jetbrains.compose.resources.StringResource
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

class DashboardCategoriesViewItem(
    categories: List<String>,
    val selectedIndex: Int,
): BaseViewItem<String>(categories, Type) {
    companion object {
        const val Type = 1200
    }

    override fun equalsByContent(other: BaseViewItem<*>): Boolean {
        return super.equalsByContent(other) &&
                other is DashboardCategoriesViewItem
                && selectedIndex == other.selectedIndex
    }
}

class DashboardHeadlineViewItem(
    id: String,
    val title: String,
    val description: HtmlString?,
    val sourceName: String,
    val sourceCategory: String,
    val date: Instant,
    val link: String,
    val isRead: Boolean,
): BaseViewItem<String>(id, Type) {
    companion object {
        const val Type = 1201
    }

    override fun equalsByContent(other: BaseViewItem<*>): Boolean {
        return super.equalsByContent(other) &&
                other is DashboardHeadlineViewItem &&
                isRead == other.isRead
    }
}

class DashboardTryAgainViewItem(
    val errorText: StringResourceWrapper,
    val tryAgainActionText: StringResourceWrapper,
): BaseViewItem<Unit>(Unit, Type) {
    companion object {
        const val Type = 1202
    }
}

class DashboardExpandViewItem(
    expandType: ExpandType,
    val isExpanded: Boolean,
): BaseViewItem<DashboardExpandViewItem.ExpandType>(expandType, Type) {
    enum class ExpandType {
        Headline,
        CardSets,
    }

    companion object {
        const val Type = 1203
    }

    override fun equalsByContent(other: BaseViewItem<*>): Boolean {
        return super.equalsByContent(other) &&
                other is DashboardExpandViewItem &&
                isExpanded == other.isExpanded
    }
}

class DashboardOpenCardSetsItem(
    val tagIndex: Int,
    val tagName: String,
): BaseViewItem<String>(tagName, Type) {
    companion object {
        const val Type = 1205
    }
}

class HintViewItem(
    hintType: HintType,
    val sectionPartType: SectionPartType = SectionPartType.SectionPartNone,
    val isPrimary: Boolean = false,
): BaseViewItem<HintType>(hintType, Type) {
    companion object {
        const val Type = 1204
    }

    override fun equalsByContent(other: BaseViewItem<*>): Boolean {
        return super.equalsByContent(other) &&
            sectionPartType == (other as HintViewItem).sectionPartType &&
            isPrimary == other.isPrimary
    }
}

class DashboardCardSetTagsViewItem(
    tags: List<String>,
    val selectedIndex: Int,
): BaseViewItem<String>(tags, Type) {
    companion object {
        const val Type = 1206
    }

    override fun equalsByContent(other: BaseViewItem<*>): Boolean {
        return super.equalsByContent(other) &&
                other is DashboardCardSetTagsViewItem
                && selectedIndex == other.selectedIndex
    }
}
