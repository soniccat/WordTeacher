package com.aglushkov.wordteacher.shared

import com.aglushkov.wordteacher.shared.R
import com.aglushkov.wordteacher.shared.features.article.vm.ArticleAnnotation
import com.aglushkov.wordteacher.shared.features.article.vm.ArticleVM
import com.aglushkov.wordteacher.shared.features.article.vm.DictAnnotationResolver
import com.aglushkov.wordteacher.shared.features.book.BookAnnotationProcessor
import com.aglushkov.wordteacher.shared.model.BookBlock
import com.aglushkov.wordteacher.shared.model.BookChunk
import com.aglushkov.wordteacher.shared.model.BookStyle
import com.aglushkov.wordteacher.shared.model.Card
import com.aglushkov.wordteacher.shared.model.CardProgress
import com.aglushkov.wordteacher.shared.model.WordTeacherWord.PartOfSpeech
import com.aglushkov.wordteacher.shared.model.nlp.ChunkType
import com.aglushkov.wordteacher.shared.model.nlp.NLPCore
import com.aglushkov.wordteacher.shared.model.nlp.NLPSentenceProcessor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import okio.Path
import okio.Path.Companion.toPath
import okio.fakefilesystem.FakeFileSystem
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@ExperimentalCoroutinesApi
@RunWith(RobolectricTestRunner::class)
// workaround for: Failed to create a Robolectric sandbox: Android SDK 37 requires Java 21 (have Java 17)
//java.lang.UnsupportedOperationException: Failed to create a Robolectric sandbox: Android SDK 37 requires Java 21 (have Java 17)
@Config(sdk = [35])
class DictAnnotationResolverTest {

    val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    val testDispatcher = StandardTestDispatcher()
    val res = RuntimeEnvironment.getApplication().resources
    val nlpCore = NLPCore(
        res,
        R.raw.en_sent,
        R.raw.en_token,
        R.raw.en_pos_maxent,
        R.raw.en_lemmatizer_dict,
        R.raw.en_chunker,
        "lemmatizer_test".toPath(),
        FakeFileSystem().apply {
            createDirectories("/lemmatizer_test/".toPath())
        },
        testDispatcher
    )
    val nlpSentenceProcessor = NLPSentenceProcessor()
    val dictAnnotationResolver = DictAnnotationResolver()

    init {
        scope.launch(testDispatcher) {
            nlpCore.load(testDispatcher)
        }

        runBlocking {
            while (!nlpCore.isInitialized()) {
                testDispatcher.scheduler.runCurrent()
            }
        }
    }

    @Test
    fun bookPhraseSpansKeepCanonicalOffsetsAcrossChunks() = runBlocking {
        val dict = createFakeDict(buildDictContent { addTerm("pick up", listOf("to lift")) })
        val left = "😀. I picked "
        val right = "up the parcel."
        val first = BookChunk(1, 0, left, BookStyle(
            listOf(BookBlock(0, left.length, "p", 2, continuesInNext = true)), emptyList(),
        ))
        val second = BookChunk(1, 1, right, BookStyle(
            listOf(BookBlock(0, right.length, "p", 2, continuedFromPrevious = true)), emptyList(),
        ))
        val processor = BookAnnotationProcessor(nlpCore)
        val selection = ArticleVM.SelectionState()
        val leftMatch = processor.annotate(first, null, second, "en", listOf(dict), emptyMap(), selection)
            .dictionaryMatches.single()
        val rightMatch = processor.annotate(second, first, null, "en", listOf(dict), emptyMap(), selection)
            .dictionaryMatches.single()
        assertEquals("pick up", leftMatch.word)
        assertEquals("picked ", left.substring(leftMatch.start, leftMatch.end))
        assertEquals("up", right.substring(rightMatch.start, rightMatch.end))
    }

    @Test
    fun bookHighlightingSelectionsApplyWithAndWithoutDictionaries() = runBlocking {
        val dict = createFakeDict(buildDictContent {
            addTerm("pick up", listOf("to lift"))
            addTerm("parcel", listOf("a package"))
        })
        val text = "I picked up the parcel."
        val chunk = BookChunk(1, 0, text, BookStyle(listOf(BookBlock(0, text.length, "p", 2)), emptyList()))
        val date = Instant.fromEpochMilliseconds(0)
        val card = Card(
            remoteId = "",
            creationDate = date,
            modificationDate = date,
            term = "parcel",
            definitions = emptyList(),
            definitionTermSpans = emptyList(),
            partOfSpeech = PartOfSpeech.Undefined,
            examples = emptyList(),
            exampleTermSpans = emptyList(),
            progress = CardProgress(currentLevel = 3),
            needToUpdateDefinitionSpans = false,
            needToUpdateExampleSpans = false,
            creationId = "parcel",
        )
        val cards = mapOf((card.term to card.partOfSpeech) to card)
        val processor = BookAnnotationProcessor(nlpCore)
        val selection = ArticleVM.SelectionState()

        val phrasesOnly = processor.annotate(chunk, null, null, "en", listOf(dict), cards, selection)
        assertEquals(listOf("pick up"), phrasesOnly.dictionaryMatches.map { it.word })
        val withSingleWords = processor.annotate(
            chunk, null, null, "en", listOf(dict), cards, selection.toggleFilterDictSingleWords(),
        )
        assertEquals(setOf("pick up", "parcel"), withSingleWords.dictionaryMatches.map { it.word }.toSet())

        val textSelection = selection.toggleDictionary(dict.path.name)
            .togglePhrase(ChunkType.NP).togglePartOfSpeech(PartOfSpeech.Noun)
        val textHighlights = processor.annotate(chunk, null, null, "en", listOf(dict), cards, textSelection)
        assertTrue(textHighlights.dictionaryMatches.isEmpty())
        val progress = textHighlights.highlights.single { it.annotation is ArticleAnnotation.LearnProgress }
        assertEquals("parcel", text.substring(progress.start, progress.end))
        assertEquals(3, (progress.annotation as ArticleAnnotation.LearnProgress).learnLevel)
        assertTrue(textHighlights.highlights.any { it.annotation is ArticleAnnotation.Phrase })
        assertTrue(textHighlights.highlights.any { it.annotation is ArticleAnnotation.PartOfSpeech })

        val disabled = textSelection.toggleCardSetWords().togglePhrase(ChunkType.NP).togglePartOfSpeech(PartOfSpeech.Noun)
        val noHighlights = processor.annotate(chunk, null, null, "en", listOf(dict), cards, disabled)
        assertTrue(noHighlights.highlights.isEmpty())
    }

    @Test
    fun testPhrasalVerb() {
        val dict = createFakeDict(
            buildDictContent {
                addTerm("make up", listOf("def1"))
            }
        )

        val nlpSentence = nlpSentenceProcessor.processString("I've made up this idea", nlpCore)
        val annotations = dictAnnotationResolver.resolve(
            listOf(dict),
            nlpSentence,
            nlpSentence.phrases()
        )

        assertEquals(1, annotations.size)
        assertEquals("make up", annotations.first().entry.word)
    }

    @Test
    fun testPhrasalVerbWithQuote() {
        val dict = createFakeDict(
            buildDictContent {
                addTerm("talk into", listOf("def1"))
            }
        )

        val nlpSentence = nlpSentenceProcessor.processString("He told me \"Talk him into this\"", nlpCore)
        val annotations = dictAnnotationResolver.resolve(
            listOf(dict),
            nlpSentence,
            nlpSentence.phrases()
        )

        assertEquals(1, annotations.size)
        assertEquals("talk into", annotations.first().entry.word)
    }

    @Test
    fun testPhrasalVerbWithNounPhrase() {
        val dict = createFakeDict(
            buildDictContent {
                addTerm("talk into", listOf("def1"))
            }
        )

        val nlpSentence = nlpSentenceProcessor.processString("He have talked my best friend into it", nlpCore)
        val annotations = dictAnnotationResolver.resolve(
            listOf(dict),
            nlpSentence,
            nlpSentence.phrases()
        )

        assertEquals(1, annotations.size)
        assertEquals("talk into", annotations.first().entry.word)
    }

    @Test
    fun testPhrasalVerbBeOn() {
        val dict = createFakeDict(
            buildDictContent {
                addTerm("be on", listOf("def1"))
            }
        )

        val nlpSentence = nlpSentenceProcessor.processString("In fact, many phrasal verbs are distinct variations on the same values verb, which can add to the confusion", nlpCore)
        val annotations = dictAnnotationResolver.resolve(
            listOf(dict),
            nlpSentence,
            nlpSentence.phrases()
        )

        assertEquals(0, annotations.size)
    }

    @Test
    fun testTwoPhrasalVerbsGetOver() {
        val dict = createFakeDict(
            buildDictContent {
                addTerm("get over", listOf("def1"))
                addTerm("get over with", listOf("def1"))
            }
        )

        val nlpSentence = nlpSentenceProcessor.processString("Let’s look at the phrasal verb get over as an example", nlpCore)
        val annotations = dictAnnotationResolver.resolve(
            listOf(dict),
            nlpSentence,
            nlpSentence.phrases()
        )

        assertEquals(1, annotations.size)
        assertEquals("get over", annotations.first().entry.word)
    }

    @Test
    fun testPhrasalVerbPickUpAtTheBeginning() {
        val dict = createFakeDict(
            buildDictContent {
                addTerm("pick up", listOf("def1"))
            }
        )

        val nlpSentence = nlpSentenceProcessor.processString("Pick it up and carry it to the kitchen.", nlpCore)
        val annotations = dictAnnotationResolver.resolve(
            listOf(dict),
            nlpSentence,
            nlpSentence.phrases()
        )

        assertEquals(1, annotations.size)
        assertEquals("pick up", annotations.first().entry.word)
    }

    @Test
    fun testPhraseHighlight() {
        val dict = createFakeDict(
            buildDictContent {
                addTerm("much as", listOf("def1"))
            }
        )

        val nlpSentence = nlpSentenceProcessor.processString("Phrasal verbs are two or more words that together act as a completely new word, with a meaning separate from the original words", nlpCore)
        val annotations = dictAnnotationResolver.resolve(
            listOf(dict),
            nlpSentence,
            nlpSentence.phrases()
        )

        assertEquals(0, annotations.size)
    }

    @Test
    fun testPhraseHighlightWithNounPhraseInTheMiddle() {
        val dict = createFakeDict(
            buildDictContent {
                addTerm("turn", listOf("def0"))
                addTerm("turn off", listOf("def1"))
                addTerm("turn the boat", listOf("def2"))
            }
        )

        val nlpSentence = nlpSentenceProcessor.processString("Please turn the radio off now", nlpCore)
        val annotations = dictAnnotationResolver.resolve(
            listOf(dict),
            nlpSentence,
            nlpSentence.phrases()
        )

        assertEquals(1, annotations.filter { it.entry.word.contains(' ')}.size)
    }

    @Test
    fun testNounHighlight() {
        val dict = createFakeDict(
            buildDictContent {
                addTerm("verb", listOf("def1"))
            }
        )

        val nlpSentence = nlpSentenceProcessor.processString("Phrasal verbs are two or more words", nlpCore)
        val annotations = dictAnnotationResolver.resolve(
            listOf(dict),
            nlpSentence,
            nlpSentence.phrases()
        )

        assertEquals(1, annotations.size)
    }

    @Test
    fun testNounPhraseHighlight() {
        val dict = createFakeDict(
            buildDictContent {
                addTerm("rising star", listOf("def1"))
            }
        )

        val nlpSentence = nlpSentenceProcessor.processString("One key is you gotta catch a rising star at just the right moment.", nlpCore)
        val annotations = dictAnnotationResolver.resolve(
            listOf(dict),
            nlpSentence,
            nlpSentence.phrases()
        )

        assertEquals(1, annotations.size)
    }
}
