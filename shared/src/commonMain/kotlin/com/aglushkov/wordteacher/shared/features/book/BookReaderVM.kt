package com.aglushkov.wordteacher.shared.features.book

import androidx.datastore.preferences.core.stringPreferencesKey
import com.aglushkov.wordteacher.shared.features.article.vm.ArticleVM
import com.aglushkov.wordteacher.shared.features.definitions.vm.DefinitionsContext
import com.aglushkov.wordteacher.shared.features.definitions.vm.DefinitionsVM
import com.aglushkov.wordteacher.shared.features.definitions.vm.DefinitionsWordContext
import com.aglushkov.wordteacher.shared.features.definitions.vm.toPartsOfSpeechFilter
import com.aglushkov.wordteacher.shared.general.Logger
import com.aglushkov.wordteacher.shared.general.Quadruple
import com.aglushkov.wordteacher.shared.general.TimeSource
import com.aglushkov.wordteacher.shared.general.ViewModel
import com.aglushkov.wordteacher.shared.general.e
import com.aglushkov.wordteacher.shared.general.resource.Resource
import com.aglushkov.wordteacher.shared.general.settings.SettingStore
import com.aglushkov.wordteacher.shared.general.settings.serializable
import com.aglushkov.wordteacher.shared.general.settings.settingJsonCoder
import com.aglushkov.wordteacher.shared.model.Book
import com.aglushkov.wordteacher.shared.model.BookAsset
import com.aglushkov.wordteacher.shared.model.BookChunk
import com.aglushkov.wordteacher.shared.model.BookLink
import com.aglushkov.wordteacher.shared.model.BookLocator
import com.aglushkov.wordteacher.shared.model.BookReadingProgress
import com.aglushkov.wordteacher.shared.model.BookTarget
import com.aglushkov.wordteacher.shared.model.WordTeacherWord
import com.aglushkov.wordteacher.shared.model.nlp.ChunkType
import com.aglushkov.wordteacher.shared.model.nlp.NLPCore
import com.aglushkov.wordteacher.shared.repository.book.BookRepository
import com.aglushkov.wordteacher.shared.repository.cardset.CardsRepository
import com.aglushkov.wordteacher.shared.repository.dict.DictRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

data class BookReaderLocation(val index: BookReaderIndex, val target: BookLocator, val revision: Int)

open class BookReaderVM(
    val bookId: Long,
    val definitions: DefinitionsVM,
    private val repository: BookRepository,
    dictRepository: DictRepository,
    private val cardsRepository: CardsRepository,
    private val settings: SettingStore,
    nlpCore: NLPCore,
    private val timeSource: TimeSource,
) : ViewModel() {
    private val mutableBook = MutableStateFlow<Resource<Book>>(Resource.Loading())
    val book = mutableBook.asStateFlow()
    private val mutableLocation = MutableStateFlow<BookReaderLocation?>(null)
    val location = mutableLocation.asStateFlow()
    private val mutableChunks = MutableStateFlow<Map<BookChunkKey, BookChunk>>(emptyMap())
    val chunks = mutableChunks.asStateFlow()
    private val mutableAnnotations = MutableStateFlow<Map<BookChunkKey, BookChunkAnnotations>>(emptyMap())
    val annotations = mutableAnnotations.asStateFlow()
    private val mutableContentError = MutableStateFlow(false)
    val contentError = mutableContentError.asStateFlow()
    private val mutableShowDefinition = MutableStateFlow(false)
    val showDefinition = mutableShowDefinition.asStateFlow()
    val selectionState = settings.prefs.map { prefs ->
        prefs.serializable<ArticleVM.SelectionState>(SELECTION_STATE_KEY.name) ?: ArticleVM.SelectionState()
    }.stateIn(viewModelScope, SharingStarted.Eagerly, settings.serializable(SELECTION_STATE_KEY.name) ?: ArticleVM.SelectionState())
    val dictPaths = dictRepository.dicts.map { resource ->
        resource.map { dicts -> dicts.orEmpty().map { it.path.name } }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(), Resource.Uninitialized())
    private val mutableCanReturn = MutableStateFlow(false)
    val canReturn = mutableCanReturn.asStateFlow()
    private val viewport = MutableStateFlow<IntRange?>(null)
    private val retry = MutableStateFlow(0)
    private val cachedChunks = LinkedHashMap<BookChunkKey, BookChunk>()
    private val progressWrites = Channel<BookReadingProgress>(Channel.CONFLATED)
    private val previousPositions = ArrayDeque<BookLocator>()
    private var primaryIndex: BookReaderIndex? = null
    private var currentPosition: BookLocator? = null
    private var currentTarget: BookTarget? = null
    private var revision = 0
    private var loadJob: Job? = null

    init {
        reload()
        viewModelScope.launch {
            combine(location.map { it?.index }.distinctUntilChanged(), viewport, retry) { index, visible, attempt ->
                val keys = if (index == null || visible == null) emptyList() else requestedKeys(index, visible)
                keys to attempt
            }.distinctUntilChanged().collectLatest { (keys, _) -> loadChunks(keys) }
        }

        viewModelScope.launch(Dispatchers.Default.limitedParallelism(1)) {
            val processor = BookAnnotationProcessor(nlpCore)
            val cardProgress = cardsRepository.cards.map { resource ->
                resource.data().orEmpty().associateBy { it.term to it.partOfSpeech }
            }.distinctUntilChanged()
            var previousSelection = selectionState.value
            combine(chunks, dictRepository.dicts, cardProgress, selectionState) { chunks, dicts, cards, selection ->
                Quadruple(chunks, dicts.data().orEmpty(), cards, selection)
            }.collectLatest { (loadedChunks, dictionaries, cards, selection) ->
                val matches = if (previousSelection == selection) {
                    annotations.value.filterKeys { it in loadedChunks }.toMutableMap()
                } else {
                    mutableMapOf()
                }
                previousSelection = selection
                mutableAnnotations.value = matches.toMap()
                val publication = book.value.data() ?: return@collectLatest
                val languages = publication.sections.associate { it.id to (it.language ?: publication.metadata.language) }
                try {
                    for ((key, chunk) in loadedChunks) {
                        matches[key] = processor.annotate(chunk,
                            loadedChunks[key.copy(chunkIndex = key.chunkIndex - 1)],
                            loadedChunks[key.copy(chunkIndex = key.chunkIndex + 1)],
                            languages[key.sectionId], dictionaries, cards, selection)
                        mutableAnnotations.value = matches.toMap()
                    }
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    Logger.e("Book annotation failed: ${error.message}", "BookReaderVM")
                }
            }
        }

        // Closing the reader closes the queue. The writer drains the most recent position.
        CoroutineScope(Dispatchers.IO + SupervisorJob()).launch {
            for (progress in progressWrites) {
                try {
                    repository.saveProgress(bookId, progress)
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    Logger.e("Book reading position could not be saved: ${error.message}", "BookReaderVM")
                }
            }
        }
    }

    fun reload() {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            mutableBook.value = Resource.Loading()
            try {
                val publication = repository.open(bookId) ?: throw NoSuchElementException()
                primaryIndex = BookReaderIndex(publication.sections.filter { it.isLinear })
                mutableBook.value = Resource.Loaded(publication)
                val locator = restorePosition(publication)
                    ?: checkNotNull(primaryIndex?.keyAt(0)).locator()
                goTo(locator, publication.progress?.sourceTarget)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                mutableBook.value = Resource.Error(error, canTryAgain = true)
            }
        }
    }

    private suspend fun restorePosition(publication: Book): BookLocator? {
        val progress = publication.progress ?: return null
        val section = publication.sections.firstOrNull { it.id == progress.locator.sectionId }
        if (progress.contentVersion == publication.contentVersion &&
            section != null && progress.locator.chunkIndex in 0 until section.chunkCount
        ) return progress.locator
        val target = progress.sourceTarget
        if (target != null && target.fragmentId.isNotEmpty()) {
            repository.resolve(bookId, target)?.let { return it }
        }
        val remappedSection = publication.sections.firstOrNull { it.resourceKey == target?.resourceKey } ?: section
        if (remappedSection == null || remappedSection.chunkCount == 0L) return null
        val start = (progress.locator.chunkIndex - 2).coerceIn(0, remappedSection.chunkCount - 1)
        progress.textContext?.takeIf { it.isNotBlank() }?.let { context ->
            repository.loadChunks(bookId, remappedSection.id, start, 5).firstNotNullOfOrNull { chunk ->
                chunk.text.indexOf(context).takeIf { it >= 0 }?.let { BookLocator(chunk.sectionId, chunk.index, it) }
            }?.let { return it }
        }
        return BookLocator(remappedSection.id, 0)
    }

    fun onViewport(first: Int, last: Int) {
        viewport.value = first..last.coerceIn(first, first + 11)
    }

    fun retryContent() = retry.update { it + 1 }

    private fun requestedKeys(index: BookReaderIndex, visible: IntRange): List<BookChunkKey> =
        (visible + listOf(visible.first - 1, visible.last + 1)).mapNotNull(index::keyAt)

    private suspend fun loadChunks(keys: List<BookChunkKey>) {
        mutableContentError.value = false
        val pages = linkedMapOf<BookChunkKey, BookChunk>()
        for (key in keys) cachedChunks.remove(key)?.let { cachedChunks[key] = it; pages[key] = it }
        mutableChunks.value = pages.toMap()
        for (key in keys) {
            if (key in pages) continue
            try {
                val chunk = repository.loadChunks(bookId, key.sectionId, key.chunkIndex, 1).firstOrNull()
                    ?.takeIf { it.index == key.chunkIndex } ?: throw NoSuchElementException()
                cachedChunks[key] = chunk
                if (cachedChunks.size > 18) cachedChunks.remove(cachedChunks.keys.first())
                pages[key] = chunk
                mutableChunks.value = pages.toMap()
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                mutableContentError.value = true
            }
        }
    }

    fun goTo(locator: BookLocator, source: BookTarget? = null) {
        val publication = book.value.data() ?: return
        val section = publication.sections.firstOrNull { it.id == locator.sectionId } ?: return
        val index = if (section.isLinear) primaryIndex else BookReaderIndex(listOf(section))
        val position = index?.indexOf(locator.chunkKey()) ?: return
        currentTarget = source
        currentPosition = null
        mutableLocation.value = BookReaderLocation(index, locator, ++revision)
        viewport.value = position..position
    }

    suspend fun follow(link: BookLink): Boolean {
        val target = link.target ?: return false
        val locator = repository.resolve(bookId, target) ?: return false
        val previous = currentPosition ?: location.value?.target
        if (previous != null && previous != locator) {
            if (previousPositions.size == 24) previousPositions.removeFirst()
            previousPositions.addLast(previous)
            mutableCanReturn.value = true
        }
        goTo(locator, target)
        return true
    }

    fun returnToText() {
        val locator = previousPositions.removeLastOrNull() ?: return
        mutableCanReturn.value = previousPositions.isNotEmpty()
        goTo(locator)
    }

    fun recordPosition(locator: BookLocator, revision: Int) {
        if (location.value?.revision != revision || currentPosition == locator) return
        val publication = book.value.data() ?: return
        val section = publication.sections.firstOrNull { it.id == locator.sectionId } ?: return
        val text = chunks.value[locator.chunkKey()]?.text ?: return
        val offset = locator.utf16Offset.coerceIn(0, text.length)
        val safeOffset = if (offset in text.indices && text[offset].isLowSurrogate()) (offset - 1).coerceAtLeast(0) else offset
        val position = locator.copy(utf16Offset = safeOffset)
        currentPosition = position
        val contextEnd = (safeOffset + 70).coerceAtMost(text.length).let {
            if (it in text.indices && text[it].isLowSurrogate()) it - 1 else it
        }
        val source = currentTarget?.takeIf { it.resourceKey == section.resourceKey && position == location.value?.target }
            ?: BookTarget(section.resourceKey)
        progressWrites.trySend(BookReadingProgress(position, publication.contentVersion, timeSource.timeInMilliseconds(),
            source, text.substring(safeOffset, contextEnd).takeIf { it.isNotBlank() }))
    }

    suspend fun asset(id: String): BookAsset? = repository.asset(bookId, id)

    suspend fun setComplete(complete: Boolean) {
        val current = book.value.data() ?: return
        repository.setComplete(bookId, complete)
        mutableBook.value = Resource.Loaded(current.copy(isComplete = complete))
    }

    fun define(chunk: BookChunk, offset: Int, raw: Boolean) {
        val phrase = if (raw) null else annotations.value[BookChunkKey(chunk.sectionId, chunk.index)]?.dictionaryMatches
            ?.firstOrNull { offset in it.start until it.end }
        val block = chunk.style.blocks.firstOrNull { offset in it.start until it.end } ?: return
        val text = chunk.text.substring(block.start, block.end)
        val relative = offset - block.start
        val word = phrase?.word ?: WORD.findAll(text).firstOrNull { relative in it.range }?.value ?: return
        val parts = phrase?.partsOfSpeech.orEmpty()
        val example = phrase?.example ?: text.substring((relative - 100).coerceAtLeast(0), (relative + 120).coerceAtMost(text.length))
        val contexts = parts.ifEmpty { listOf(WordTeacherWord.PartOfSpeech.Undefined) }
            .associateWith { DefinitionsWordContext(listOf(example)) }
        definitions.onWordSubmitted(word, parts.toPartsOfSpeechFilter(), DefinitionsContext(contexts), "BookReader")
        mutableShowDefinition.value = true
    }

    fun closeDefinition() { mutableShowDefinition.value = false }

    fun onCardSetWordSelectionChanged() = updateSelection { it.toggleCardSetWords() }

    fun onFilterDictSingleWordEntriesChanged() = updateSelection { it.toggleFilterDictSingleWords() }

    fun onDictSelectionChanged(dictPath: String) = updateSelection { it.toggleDictionary(dictPath) }

    fun onPhraseSelectionChanged(phraseType: ChunkType) = updateSelection { it.togglePhrase(phraseType) }

    fun onPartOfSpeechSelectionChanged(partOfSpeech: WordTeacherWord.PartOfSpeech) =
        updateSelection { it.togglePartOfSpeech(partOfSpeech) }

    private fun updateSelection(transform: (ArticleVM.SelectionState) -> ArticleVM.SelectionState) {
        settings.edit { prefs ->
            val selection = prefs.serializable<ArticleVM.SelectionState>(SELECTION_STATE_KEY.name) ?: ArticleVM.SelectionState()
            prefs[SELECTION_STATE_KEY] = settingJsonCoder.encodeToString(transform(selection))
        }
    }

    override fun onCleared() {
        progressWrites.close()
        cardsRepository.cancel()
        super.onCleared()
    }

    private companion object {
        val SELECTION_STATE_KEY = stringPreferencesKey("bookSelectionState")
        val WORD = Regex("""[\p{L}\p{M}\p{N}]+(?:['’\-][\p{L}\p{M}\p{N}]+)*""")
    }
}
