package com.aglushkov.wordteacher.shared.features.articles.vm

import com.aglushkov.wordteacher.shared.features.cardsets.vm.SectionPartType
import com.aglushkov.wordteacher.shared.general.item.BaseViewItem
import com.aglushkov.wordteacher.shared.model.Article

class ArticleViewItem(
    val articleId: Long,
    val name: String,
    val date: String,
    val isRead: Boolean,
    val sectionPartType: SectionPartType = SectionPartType.SectionPartNone,
    val withTopDivider: Boolean = true,
    val withShadow: Boolean = false,
): BaseViewItem<Long>(articleId, Type) {
    companion object {
        const val Type = 200
    }

    override fun equalsByContent(other: BaseViewItem<*>): Boolean {
        return super.equalsByContent(other) && other is ArticleViewItem && date == other.date &&
                isRead == other.isRead &&
                sectionPartType == other.sectionPartType &&
                withTopDivider == other.withTopDivider &&
                withShadow == other.withShadow
    }
}
