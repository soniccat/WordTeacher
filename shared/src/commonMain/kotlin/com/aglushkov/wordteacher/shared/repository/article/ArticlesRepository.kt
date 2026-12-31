package com.aglushkov.wordteacher.shared.repository.article

import com.aglushkov.wordteacher.shared.general.Logger
import com.aglushkov.wordteacher.shared.general.TimeSource
import com.aglushkov.wordteacher.shared.general.article_parser.ArticleDraft
import com.aglushkov.wordteacher.shared.general.extensions.asFlow
import com.aglushkov.wordteacher.shared.general.extensions.updateLoadedData
import com.aglushkov.wordteacher.shared.general.extensions.collectUntilLoaded
import com.aglushkov.wordteacher.shared.general.resource.Resource
import com.aglushkov.wordteacher.shared.general.resource.loadResourceWithProgress
import com.aglushkov.wordteacher.shared.general.resource.onData
import com.aglushkov.wordteacher.shared.general.settings.SettingStore
import com.aglushkov.wordteacher.shared.general.settings.serializable
import com.aglushkov.wordteacher.shared.general.settings.setSerializable
import com.aglushkov.wordteacher.shared.general.v
import com.aglushkov.wordteacher.shared.model.Article
import com.aglushkov.wordteacher.shared.model.ShortArticle
import com.aglushkov.wordteacher.shared.model.nlp.NLPCore
import com.aglushkov.wordteacher.shared.model.nlp.NLPSentence
import com.aglushkov.wordteacher.shared.model.nlp.NLPSentenceProcessor
import com.aglushkov.wordteacher.shared.repository.db.AppDatabase

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope

class ArticlesRepository(
    private val database: AppDatabase,
    private val nlpCore: NLPCore,
    private val nlpSentenceProcessor: NLPSentenceProcessor,
    private val articleSettingsProvider: () -> SettingStore,
    private val timeSource: TimeSource,
) {
    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private val stateFlow = MutableStateFlow<Resource<List<ShortArticle>>>(Resource.Loading())

    val shortArticles: StateFlow<Resource<List<ShortArticle>>> = stateFlow

    // reading progress map
    val lastFirstVisibleItemMap: MutableStateFlow<Resource<Map<Long, Int>>> = MutableStateFlow(Resource.Loading())
    private var updateFirstVisibleItemMapJob: Job? = null

    init {
        scope.launch(Dispatchers.IO) {
            val settings = articleSettingsProvider()
            lastFirstVisibleItemMap.update {
                Resource.Loaded(settings.serializable(FIRSTITEMINDEX_STATE_KEY) ?: emptyMap<Long, Int>())
            }

            // listen changes to store
            lastFirstVisibleItemMap.collect {
                updateFirstVisibleItemMapJob?.cancel()
                updateFirstVisibleItemMapJob = launch {
                    delay(200)
                    settings.setSerializable(FIRSTITEMINDEX_STATE_KEY, it.data().orEmpty())
                }
            }
        }

        scope.launch(Dispatchers.IO) {
            database.articles.selectAllShortArticles().asFlow().collect {
                val result = it.executeAsList()
                Logger.v("ArticleRepository loaded ${result.size} articles")
                stateFlow.value = Resource.Loaded(result)
            }
        }
    }

    fun updateLastFirstVisibleItem(id: Long, itemIndex: Int) {
        scope.launch(Dispatchers.IO) {
            lastFirstVisibleItemMap.collectUntilLoaded()
            lastFirstVisibleItemMap.value.onData { data ->
                if (data[id] != itemIndex) {
                    lastFirstVisibleItemMap.updateLoadedData(defaultData = emptyMap()) {
                        it + (id to itemIndex)
                    }
                }
            }
        }
    }

    fun offsetLastFirstVisibleItem(offset: Int) {
        scope.launch(Dispatchers.IO) {
            lastFirstVisibleItemMap.collectUntilLoaded()
            lastFirstVisibleItemMap.value.onData { data ->
                lastFirstVisibleItemMap.updateLoadedData(defaultData = emptyMap()) {
                    it.mapValues { entry -> maxOf(0, entry.value + offset) }
                }
            }
        }
    }

    fun createArticle(title: String, text: String, link: String?): Flow<Resource<Article>> =
        createArticle(title, ArticleDraft(text), link)

    fun createArticle(title: String, draft: ArticleDraft, link: String?): Flow<Resource<Article>> =
        loadResourceWithProgress(
            loader = channelFlow {
                nlpCore.waitUntilInitialized()
                val nlp = nlpCore.clone()
                val projected = draft.projectSentences {
                    ensureActive()
                    nlp.sentenceSpans(it)
                }
                val time = timeSource.timeInMilliseconds()
                val article = database.transactionWithResult {
                    val articleId = database.articles.run {
                        insert(title, time, link, projected.style)
                        checkNotNull(insertedArticleId())
                    }

                    val sentences = projected.sentences.mapIndexed { index, text ->
                        ensureActive()
                        val sentence = NLPSentence(articleId, index.toLong(), text)
                        nlpSentenceProcessor.process(sentence, nlp, normalize = false)
                        database.sentencesNLP.insert(sentence)
                        trySend((index + 1).toFloat() / projected.sentences.size to null)
                        sentence
                    }
                    Article(articleId, title, time, link, false, sentences, projected.style)
                }
                send(1f to article)
            }.flowOn(Dispatchers.IO)
        )

    suspend fun removeArticle(articleId: Long) = supervisorScope {
        scope.async(Dispatchers.IO) {
            removeArticleInternal(articleId)
        }.await()
    }

    private fun removeArticleInternal(articleId: Long) {
        database.articles.run {
            removeArticle(articleId)
        }
    }

}

private const val FIRSTITEMINDEX_STATE_KEY = "articleFirstItemState"