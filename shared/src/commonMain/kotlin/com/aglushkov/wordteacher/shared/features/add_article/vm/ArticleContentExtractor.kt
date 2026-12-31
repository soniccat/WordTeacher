package com.aglushkov.wordteacher.shared.features.add_article.vm

import com.aglushkov.wordteacher.shared.general.article_parser.ArticleDraft
import com.aglushkov.wordteacher.shared.general.article_parser.articleHttpUrl
import com.aglushkov.wordteacher.shared.general.resource.Resource
import com.aglushkov.wordteacher.shared.general.resource.ResourceRepository
import com.aglushkov.wordteacher.shared.repository.article.ArticleParserRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

data class ArticleContent(
    val title: String? = null,
    val draft: ArticleDraft = ArticleDraft(""),
)

interface ArticleContentExtractor {
    fun canExtract(uri: String): Boolean
    suspend fun extract(uri: String): Flow<Resource<ArticleContent>>
}

fun <T> ResourceRepository<T, String>.toArticleContentExtractor(
    canExtract: (uri: String) -> Boolean,
    transformer: (r: T) -> ArticleContent
): ArticleContentExtractor {
    return object : ArticleContentExtractor  {
        override fun canExtract(uri: String): Boolean {
            return canExtract(uri)
        }

        override suspend fun extract(uri: String): Flow<Resource<ArticleContent>> {
            return this@toArticleContentExtractor.load(uri).map {
                it.mapLoadedData(loadedDataTransformer = transformer)
            }
        }
    }
}

fun ArticleParserRepository.toArticleContentExtractor(): ArticleContentExtractor {
    return this.toArticleContentExtractor(
        canExtract = { articleHttpUrl(it) != null },
        transformer = { article ->
            ArticleContent(
                title = article.title,
                draft = article.draft
            )
        }
    )
}
