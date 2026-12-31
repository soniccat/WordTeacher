package com.aglushkov.wordteacher.android_app.features.add_article

import android.content.Context
import android.net.Uri
import com.aglushkov.wordteacher.shared.general.article_parser.ArticleDraft
import com.aglushkov.wordteacher.shared.general.article_parser.ArticleParser
import com.aglushkov.wordteacher.shared.general.resource.SimpleResourceRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

class ContentProviderRepository(
    private val context: Context,
) : SimpleResourceRepository<ArticleDraft, String>() {
    override suspend fun loadInternal(arg: String): ArticleDraft = withContext(Dispatchers.IO) {
        val uri = Uri.parse(arg)
        val resolver = context.contentResolver
        val text = resolver.openInputStream(uri)?.buffered()?.use {
            it.readBytes().decodeToString()
        } ?: error("Could not read article content")
        when (resolver.getType(uri)?.substringBefore(';')?.lowercase()) {
            "text/html", "application/xhtml+xml" -> {
                val coroutineContext = currentCoroutineContext()
                ArticleParser().parseFragment(text, checkCancelled = coroutineContext::ensureActive)
            }
            else -> ArticleDraft(text)
        }
    }
}
