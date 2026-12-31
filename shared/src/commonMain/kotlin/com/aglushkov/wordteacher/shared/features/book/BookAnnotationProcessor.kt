package com.aglushkov.wordteacher.shared.features.book

import com.aglushkov.wordteacher.shared.dicts.Dict
import com.aglushkov.wordteacher.shared.features.article.vm.ArticleAnnotation
import com.aglushkov.wordteacher.shared.features.article.vm.ArticleVM
import com.aglushkov.wordteacher.shared.features.article.vm.DictAnnotationResolver
import com.aglushkov.wordteacher.shared.features.article.vm.resolveTextHighlights
import com.aglushkov.wordteacher.shared.model.BookBlock
import com.aglushkov.wordteacher.shared.model.BookChunk
import com.aglushkov.wordteacher.shared.model.Card
import com.aglushkov.wordteacher.shared.model.WordTeacherWord
import com.aglushkov.wordteacher.shared.model.nlp.NLPCore
import com.aglushkov.wordteacher.shared.model.nlp.NLPSentence
import com.aglushkov.wordteacher.shared.model.nlp.NLPSentenceProcessor
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

data class BookPhrase(
    val start: Int,
    val end: Int,
    val word: String,
    val partsOfSpeech: List<WordTeacherWord.PartOfSpeech>,
    val example: String,
)

data class BookTextHighlight(val start: Int, val end: Int, val annotation: ArticleAnnotation)

data class BookChunkAnnotations(
    val dictionaryMatches: List<BookPhrase> = emptyList(),
    val highlights: List<BookTextHighlight> = emptyList(),
)

internal class BookAnnotationProcessor(private val source: NLPCore) {
    private data class ContextKey(val chunk: BookChunkKey, val hasPrefix: Boolean, val hasSuffix: Boolean)
    private data class TaggedSentence(val sentence: NLPSentence, val start: Int)
    private data class TaggedChunk(val sentences: List<TaggedSentence>)

    private var worker: NLPCore? = null
    private val processor = NLPSentenceProcessor()
    private val resolver = DictAnnotationResolver()
    private val tagged = LinkedHashMap<ContextKey, TaggedChunk>()
    private val matches = LinkedHashMap<String, List<ArticleAnnotation.DictWord>>()
    private var activeDicts: List<Dict> = emptyList()

    suspend fun annotate(
        chunk: BookChunk,
        previous: BookChunk?,
        next: BookChunk?,
        language: String?,
        dictionaries: List<Dict>,
        cards: Map<Pair<String, WordTeacherWord.PartOfSpeech>, Card>,
        selection: ArticleVM.SelectionState,
    ): BookChunkAnnotations {
        val dicts = selection.selectedDictionaries(dictionaries)
        val showCardProgress = selection.cardSetWords && cards.isNotEmpty()
        if (dicts.isEmpty() && !showCardProgress && selection.partsOfSpeech.isEmpty() && selection.phrases.isEmpty()) {
            return BookChunkAnnotations()
        }
        if (activeDicts != dicts) {
            matches.clear()
            activeDicts = dicts
        }
        val core = worker ?: source.waitUntilInitialized().clone().also { worker = it }
        val cacheKey = ContextKey(BookChunkKey(chunk.sectionId, chunk.index), previous != null, next != null)
        val sentences = tagged.remove(cacheKey) ?: TaggedChunk(tag(chunk, previous, next, language, core))
        tagged[cacheKey] = sentences
        if (tagged.size > 18) tagged.remove(tagged.keys.first())
        val dictionaryMatches = mutableListOf<BookPhrase>()
        val highlights = mutableListOf<BookTextHighlight>()
        for ((sentence, start) in sentences.sentences) {
            currentCoroutineContext().ensureActive()
            if (sentence.tokenSpans.isEmpty()) continue
            val phrases = sentence.phrases()
            for (highlight in resolveTextHighlights(sentence, phrases, cards, selection)) {
                val from = (start + highlight.start).coerceAtLeast(0)
                val to = (start + highlight.end).coerceAtMost(chunk.text.length)
                if (from < to) highlights.add(BookTextHighlight(from, to, highlight))
            }
            if (dicts.isEmpty()) continue
            val hits = matches.remove(sentence.text) ?: resolver.resolve(dicts, sentence, phrases)
            matches[sentence.text] = hits
            if (matches.size > 128) matches.remove(matches.keys.first())
            for (hit in hits) {
                if (!selection.includesDictionaryEntry(hit.entry.word)) continue
                val from = (start + hit.start).coerceAtLeast(0)
                val to = (start + hit.end).coerceAtMost(chunk.text.length)
                if (from < to) dictionaryMatches.add(BookPhrase(from, to, hit.entry.word, hit.entry.partOfSpeeches, sentence.text))
            }
        }
        return BookChunkAnnotations(
            dictionaryMatches.distinct().sortedWith(compareBy<BookPhrase> { it.start }.thenByDescending { it.end }),
            highlights,
        )
    }

    private suspend fun tag(
        chunk: BookChunk,
        previous: BookChunk?,
        next: BookChunk?,
        language: String?,
        core: NLPCore,
    ): List<TaggedSentence> = buildList {
        for (block in chunk.style.blocks) {
            currentCoroutineContext().ensureActive()
            if (block.start >= block.end) continue
            val blockLanguage = block.attributes.language()
                ?: block.ancestors.asReversed().firstNotNullOfOrNull { it.attributes.language() }
                ?: language
            if (blockLanguage?.substringBefore('-')?.equals("en", ignoreCase = true) == false) continue
            val prefix = if (block.continuedFromPrevious) previous.edge(block, tail = true) else ""
            val suffix = if (block.continuesInNext) next.edge(block, tail = false) else ""
            val text = prefix + chunk.text.substring(block.start, block.end) + suffix
            val base = block.start - prefix.length
            // Keep the text in canonical UTF-16 coordinates through tagging.
            for (span in core.sentenceSpans(text)) {
                if (span.end + base <= block.start || span.start + base >= block.end) continue
                val sentence = processor.processString(text.substring(span.start, span.end), core, normalize = false)
                add(TaggedSentence(sentence, span.start + base))
            }
        }
    }

    private fun Map<String, String>.language() = get("lang") ?: get("xml:lang")

    private fun BookChunk?.edge(block: BookBlock, tail: Boolean): String {
        if (this == null) return ""
        val neighbor = if (tail) style.blocks.lastOrNull() else style.blocks.firstOrNull()
        if (neighbor?.elementId != block.elementId) return ""
        return text.substring(neighbor.start, neighbor.end)
    }
}
