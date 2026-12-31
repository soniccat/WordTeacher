package com.aglushkov.wordteacher.shared.features.article.views

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import com.aglushkov.wordteacher.shared.di.LocalIsDarkTheme
import com.aglushkov.wordteacher.shared.features.article.vm.ArticleAnnotation
import com.aglushkov.wordteacher.shared.features.article.vm.ArticleVM
import com.aglushkov.wordteacher.shared.features.article.vm.ArticleImageViewItem
import com.aglushkov.wordteacher.shared.features.article.vm.ArticleVideoViewItem
import com.aglushkov.wordteacher.shared.features.article.vm.ParagraphPart
import com.aglushkov.wordteacher.shared.features.article.vm.ParagraphViewItem
import com.aglushkov.wordteacher.shared.features.dashboard.vm.HintViewItem
import com.aglushkov.wordteacher.shared.features.definitions.views.BottomSheetStates
import com.aglushkov.wordteacher.shared.features.definitions.views.DefinitionBottomSheet
import com.aglushkov.wordteacher.shared.general.BackHandler
import com.aglushkov.wordteacher.shared.general.LocalAppTypography
import com.aglushkov.wordteacher.shared.general.LocalDimens
import com.aglushkov.wordteacher.shared.general.LocalDimensWord
import com.aglushkov.wordteacher.shared.general.item.BaseViewItem
import com.aglushkov.wordteacher.shared.general.resource.StringResourceWrapper
import com.aglushkov.wordteacher.shared.general.resource.isLoaded
import com.aglushkov.wordteacher.shared.general.resource.on
import com.aglushkov.wordteacher.shared.general.resources.resolve
import com.aglushkov.wordteacher.shared.general.views.HintView
import com.aglushkov.wordteacher.shared.general.views.LoadingStatusView
import com.aglushkov.wordteacher.shared.general.views.ModalSideSheet
import com.aglushkov.wordteacher.shared.general.views.SideSheetValue
import com.aglushkov.wordteacher.shared.general.views.pxToDp
import com.aglushkov.wordteacher.shared.general.views.rememberSideSheetState
import com.aglushkov.wordteacher.shared.general.views.windowInsetsHorizontalPadding
import com.aglushkov.wordteacher.shared.model.BlockKind
import com.aglushkov.wordteacher.shared.model.Header
import com.aglushkov.wordteacher.shared.model.InlineKind
import com.aglushkov.wordteacher.shared.model.WordTeacherWord
import com.aglushkov.wordteacher.shared.model.nlp.ChunkType
import com.aglushkov.wordteacher.shared.model.nlp.NLPSentence
import com.aglushkov.wordteacher.shared.model.nlp.chunkEnum
import com.aglushkov.wordteacher.shared.model.partOfSpeechEnum
import com.aglushkov.wordteacher.shared.repository.article.ArticleMediaLoader
import wordteacher.shared.generated.resources.Res
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import wordteacher.shared.generated.resources.arrow_back_24
import wordteacher.shared.generated.resources.article_empty
import wordteacher.shared.generated.resources.article_filter_24
import wordteacher.shared.generated.resources.article_mark_as_read
import wordteacher.shared.generated.resources.article_mark_as_unread

@OptIn(ExperimentalMaterialApi::class)
@Composable
fun ArticleUI(
    vm: ArticleVM,
    mediaLoader: ArticleMediaLoader<ImageBitmap>,
    modifier: Modifier = Modifier
) {
    val coroutineScope = rememberCoroutineScope()
    val state by vm.state.collectAsState()
    val article by vm.article.collectAsState()
    val dictPaths by vm.dictPaths.collectAsState()
    val paragraphs by vm.paragraphs.collectAsState()
    val data = paragraphs.data()

    val sideSheetState = rememberSideSheetState(SideSheetValue.Closed)
    val restoredLastFirstVisibleItem = remember { vm.lastFirstVisibleItem }
    val lazyColumnState = rememberLazyListState(restoredLastFirstVisibleItem)
    val visibleKeys by remember(lazyColumnState) {
        derivedStateOf { lazyColumnState.layoutInfo.visibleItemsInfo.map { it.key }.toSet() }
    }
    var playingVideoId by remember(vm) { mutableStateOf<Long?>(null) }
    playingVideoId?.let { id ->
        LaunchedEffect(id) {
            snapshotFlow { id in visibleKeys }.first { !it }
            if (playingVideoId == id) playingVideoId = null
        }
    }

    LaunchedEffect(lazyColumnState) {
        snapshotFlow { lazyColumnState.firstVisibleItemIndex }
            .filter { it != vm.lastFirstVisibleItem }
            .collect {
                vm.onFirstItemIndexChanged(it)
            }
    }

    val isLastItemVisible by remember {
        derivedStateOf {
            lazyColumnState.layoutInfo
                .visibleItemsInfo
                .lastOrNull()?.let { lastItem ->
                    lastItem.index == lazyColumnState.layoutInfo.totalItemsCount - 1
                }
        }
    }

    var lastDownPoint: Offset by remember { mutableStateOf(Offset.Zero) }
    BoxWithConstraints(
        modifier = Modifier.pointerInput(Unit){
            awaitEachGesture {
                val down = awaitFirstDown(pass = PointerEventPass.Initial)
                awaitPointerEvent(PointerEventPass.Initial)
                // have to put this line after awaitPointerEvent, otherwise coming recomposition breaks detectTapGestures in children
                lastDownPoint = down.position
            }
        },
    ) {
        val swipeableState = rememberSwipeableState(BottomSheetStates.Collapsed)
        val screenHeight = constraints.maxHeight

        BackHandler(enabled = swipeableState.currentValue != BottomSheetStates.Collapsed) {
            coroutineScope.launch {
                swipeableState.animateTo(BottomSheetStates.Collapsed)
            }
        }
        BackHandler(enabled = sideSheetState.currentValue != SideSheetValue.Closed) {
            coroutineScope.launch {
                sideSheetState.close()
            }
        }

        ModalSideSheet(
            sideSheetContent = {
                TextHighlightingSettings(
                    selectionState = state.selectionState,
                    dictPaths = dictPaths,
                    onCardSetWordSelectionChanged = vm::onCardSetWordSelectionChanged,
                    onFilterDictSingleWordEntriesChanged = vm::onFilterDictSingleWordEntriesChanged,
                    onDictSelectionChanged = vm::onDictSelectionChanged,
                    onPhraseSelectionChanged = vm::onPhraseSelectionChanged,
                    onPartOfSpeechSelectionChanged = vm::onPartOfSpeechSelectionChanged,
                )
            },
            sideSheetState = sideSheetState
        ) {
            Column(
                modifier = modifier
                    .fillMaxSize()
                    .background(color = MaterialTheme.colors.background),
            ) {
                ArticleTopBar(
                    title = article.data()?.name ?: "",
                    onBackPressed = { vm.onBackPressed() },
                    onSideSheetPressed = {
                        coroutineScope.launch {
                            sideSheetState.open()
                        }
                    }
                )

                if (data != null) {
                    LazyColumn(
                        modifier = Modifier.windowInsetsHorizontalPadding(),
                        state = lazyColumnState,
                        contentPadding = PaddingValues(
                            bottom = LocalDimensWord.current.articleHorizontalPadding + this@BoxWithConstraints.maxHeight / 2
                        )
                    ) {
                        items(
                            data,
                            key = { it.id },
                            contentType = { it.type }
                        ) { item ->
                            if (item is ArticleVideoViewItem) {
                                val visible = item.id in visibleKeys
                                ArticleVideoView(
                                    source = item.firstItem().source,
                                    loader = mediaLoader,
                                    visible = visible,
                                    playing = visible && playingVideoId == item.id,
                                    onPlay = { playingVideoId = item.id },
                                    onClose = { if (playingVideoId == item.id) playingVideoId = null },
                                )
                            } else {
                                ArticleViewItem(
                                    vm,
                                    item,
                                    mediaLoader,
                                    imageVisible = item is ArticleImageViewItem && item.id in visibleKeys,
                                    onSentenceClick = { sentence, offset ->
                                        vm.onTextClicked(sentence, offset)
                                    },
                                    onSentenceLongPressed = { sentence, offset ->
                                        vm.onTextLongPressed(sentence, offset)
                                    },
                                )
                            }
                        }
                    }
                } else {
                    LoadingStatusView(
                        resource = paragraphs,
                        loadingText = null,
                        errorText = vm.getErrorText(paragraphs)?.resolve(),
                        emptyText = stringResource(Res.string.article_empty)
                    ) {
                        vm.onTryAgainClicked()
                    }
                }
            }

            // mark as read button
            AnimatedVisibility(
                visible = isLastItemVisible ?: false,
                modifier = Modifier.align(Alignment.BottomStart),
                enter = slideInVertically(
                    initialOffsetY = { it },
                ),
                exit = slideOutVertically(
                    targetOffsetY = { it }
                ),
            ) {
                Box(
                    modifier = Modifier.fillMaxWidth()
                        .padding(LocalDimens.current.contentPadding)
                        .windowInsetsHorizontalPadding()
                ) {
                    Button(onClick = {
                        vm.onMarkAsReadUnreadClicked()
                    }) {
                        Text(
                            text = StringResourceWrapper.String(if (state.isRead) {
                                Res.string.article_mark_as_unread
                            } else {
                                Res.string.article_mark_as_read
                            }).resolve(),
                            modifier = Modifier.fillMaxWidth(),
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }

            ArticleDefinitionBottomSheet(vm, swipeableState, screenHeight)

            DropdownMenu(
                expanded = state.annotationChooserState != null,
                offset = DpOffset(lastDownPoint.x.pxToDp(), lastDownPoint.y.pxToDp() - maxHeight),
                onDismissRequest = {
                    vm.onAnnotationChooserClicked(null)
                }
            ) {
                state.annotationChooserState?.annotations?.onEachIndexed { i, word ->
                    DropdownMenuItem(
                        onClick = {
                            vm.onAnnotationChooserClicked(i)
                        }
                    ) {
                        Text(word.entry.word)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterialApi::class, ExperimentalFoundationApi::class)
@Composable
private fun ArticleDefinitionBottomSheet(
    vm: ArticleVM,
    swipeableState: SwipeableState<BottomSheetStates>,
    screenHeight: Int
) {
    LaunchedEffect("needShowWordDefinition handler") {
        var job: Job? = null
        vm.state.collect {
            if (it.needShowWordDefinition) {
                job?.cancel()
                if (swipeableState.currentValue == BottomSheetStates.Collapsed) {
                    job = launch {
                        swipeableState.animateTo(BottomSheetStates.Expanded)
                    }
                }
                vm.onWordDefinitionShown()
            }
        }
    }

    DefinitionBottomSheet(vm.definitionsVM, swipeableState, screenHeight)
}

@Composable
private fun ArticleTopBar(
    title: String,
    onBackPressed: () -> Unit,
    onSideSheetPressed: () -> Unit
) {
    TopAppBar(
        title = {
            Text(
                text = title,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        },
        navigationIcon = {
            IconButton(
                onClick = onBackPressed
            ) {
                Icon(
                    painter = painterResource(Res.drawable.arrow_back_24),
                    contentDescription = null,
                    tint = LocalContentColor.current
                )
            }
        },
        actions = {
            IconButton(
                onClick = onSideSheetPressed
            ) {
                Icon(
                    painter = painterResource(Res.drawable.article_filter_24),
                    contentDescription = null,
                    tint = LocalContentColor.current
                )
            }
        }
    )
}

@Composable
private fun ArticleViewItem(
    vm: ArticleVM,
    item: BaseViewItem<*>,
    mediaLoader: ArticleMediaLoader<ImageBitmap>,
    imageVisible: Boolean,
    onSentenceClick: (sentence: NLPSentence, offset: Int) -> Unit,
    onSentenceLongPressed: (sentence: NLPSentence, offset: Int) -> Unit,
) = when (item) {
    is ParagraphViewItem -> ArticleParagraphView(item, onSentenceClick, onSentenceLongPressed)
    is ArticleImageViewItem -> ArticleImageView(item.firstItem().source, mediaLoader, imageVisible)
    is HintViewItem -> {
        HintView(
            hintType = item.firstItem(),
            contentPadding = PaddingValues(LocalDimens.current.contentPadding),
            onHidden = { vm.onHintClicked(item.firstItem()) }
        )
    }
    else -> {
        Text(
            text = "unknown item $item"
        )
    }
}

// http://zuga.net/articles/html-heading-elements/
private val HeaderTagSizeToEmMap = mapOf(
    1 to 1.8f, // 2.0f leads to text overlapping
    2 to 1.5f,
    3 to 1.17f,
    4 to 1.0f,
    5 to 0.83f,
    6 to 0.67f,
)
private fun Header.toSpanStyle() = SpanStyle(
    fontSize = TextUnit(HeaderTagSizeToEmMap[size] ?: 1.0f, TextUnitType.Em),
    fontWeight = FontWeight.Bold,
)

private data class DisplayTextRange(val part: ParagraphPart.Text, val start: Int) {
    val end get() = start + part.end - part.start

    fun mapRange(sourceStart: Int, sourceEnd: Int, add: (Int, Int) -> Unit) {
        val from = maxOf(sourceStart, part.start)
        val to = minOf(sourceEnd, part.end)
        if (from < to) add(start + from - part.start, start + to - part.start)
    }
}

private data class ArticleDisplayText(
    val text: AnnotatedString,
    val ranges: List<DisplayTextRange>,
) {
    fun sentenceAt(offset: Int): Pair<NLPSentence, Int>? {
        val index = ranges.binarySearch {
            when {
                offset >= it.end -> -1
                offset < it.start -> 1
                else -> 0
            }
        }
        val range = ranges.getOrNull(index) ?: return null
        return range.part.source.sentence to range.part.start + offset - range.start
    }
}

private fun ParagraphViewItem.displayText(linkColor: Color): ArticleDisplayText {
    val ranges = mutableListOf<DisplayTextRange>()
    val text = buildAnnotatedString {
        for (part in items) {
            when (part) {
                is ParagraphPart.Separator -> append(part.text)
                is ParagraphPart.Text -> {
                    val range = DisplayTextRange(part, length)
                    ranges += range
                    val source = part.source
                    append(source.sentence.text.substring(part.start, part.end))
                    source.headers.forEach { span ->
                        range.mapRange(span.start, span.end) { from, to -> addStyle(span.toSpanStyle(), from, to) }
                    }
                    source.blocks.forEach { span ->
                        val style = when (span.kind) {
                            BlockKind.Preformatted -> SpanStyle(fontFamily = FontFamily.Monospace)
                            BlockKind.Caption -> SpanStyle(fontStyle = FontStyle.Italic, fontSize = 0.9.em)
                            else -> null
                        }
                        if (style != null) range.mapRange(span.start, span.end) { from, to -> addStyle(style, from, to) }
                    }
                    val decorations = mutableListOf<AnnotatedString.Range<TextDecoration>>()
                    fun decorate(decoration: TextDecoration, from: Int, to: Int) {
                        decorations += AnnotatedString.Range(decoration, from, to)
                    }
                    source.inlineSpans.forEach { span ->
                        range.mapRange(span.start, span.end) { from, to ->
                            when (span.kind) {
                                InlineKind.Underline -> decorate(TextDecoration.Underline, from, to)
                                InlineKind.Strike -> decorate(TextDecoration.LineThrough, from, to)
                                else -> addStyle(span.kind.toSpanStyle(), from, to)
                            }
                        }
                    }
                    source.links.forEach { span ->
                        range.mapRange(span.start, span.end) { from, to ->
                            addStyle(SpanStyle(color = linkColor), from, to)
                            decorate(TextDecoration.Underline, from, to)
                            addStringAnnotation(ARTICLE_LINK, span.url, from, to)
                        }
                    }
                    decorations.flatMap { listOf(it.start, it.end) }.distinct().sorted().zipWithNext { from, to ->
                        val active = decorations.filter { it.start <= from && it.end >= to }.map { it.item }.distinct()
                        if (active.isNotEmpty()) addStyle(SpanStyle(textDecoration = TextDecoration.combine(active)), from, to)
                    }
                    source.annotations.forEach { annotation ->
                        range.mapRange(annotation.start, annotation.end) { from, to -> addAnnotation(annotation, from, to) }
                    }
                }
            }
        }
    }
    return ArticleDisplayText(text, ranges)
}

private fun InlineKind.toSpanStyle(): SpanStyle = when (this) {
    InlineKind.Strong -> SpanStyle(fontWeight = FontWeight.Bold)
    InlineKind.Emphasis -> SpanStyle(fontStyle = FontStyle.Italic)
    InlineKind.Underline -> SpanStyle(textDecoration = TextDecoration.Underline)
    InlineKind.Strike -> SpanStyle(textDecoration = TextDecoration.LineThrough)
    InlineKind.Code -> SpanStyle(fontFamily = FontFamily.Monospace)
    InlineKind.Superscript -> SpanStyle(baselineShift = BaselineShift.Superscript, fontSize = 0.75.em)
    InlineKind.Subscript -> SpanStyle(baselineShift = BaselineShift.Subscript, fontSize = 0.75.em)
}

@Composable
private fun ArticleParagraphView(
    paragraphViewItem: ParagraphViewItem,
    onSentenceClick: (sentence: NLPSentence, offset: Int) -> Unit,
    onSentenceLongPressed: (sentence: NLPSentence, offset: Int) -> Unit,
) {
    val density = LocalDensity.current
    val isDarkTheme = LocalIsDarkTheme.current
    val colors = MaterialTheme.colors
    val uriHandler = LocalUriHandler.current
    val display = remember(paragraphViewItem, colors.primary) { paragraphViewItem.displayText(colors.primary) }
    val text = display.text
    val click by rememberUpdatedState(onSentenceClick)
    val longPress by rememberUpdatedState(onSentenceLongPressed)
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }

    Row(
        modifier = Modifier.fillMaxWidth().padding(
            top = if (paragraphViewItem.isHeader && !paragraphViewItem.isBelowHeader) 24.dp else 8.dp,
            start = LocalDimensWord.current.articleHorizontalPadding + 12.dp * paragraphViewItem.indent.coerceAtMost(6),
            end = LocalDimensWord.current.articleHorizontalPadding,
            bottom = if (paragraphViewItem.isHeader) 0.dp else 8.dp,
        )
    ) {
        paragraphViewItem.listLabel?.let { label ->
            Text(label, Modifier.alignByBaseline().padding(end = 8.dp), fontSize = ArticleFontSize)
        }
        Text(
            text = text,
            modifier = Modifier.weight(1f).alignByBaseline()
                .pointerInput(display, uriHandler) {
                    detectTapGestures(
                        onLongPress = { pos ->
                            val offset = layout?.articleOffsetAt(pos) ?: return@detectTapGestures
                            display.sentenceAt(offset)?.let { (sentence, local) -> longPress(sentence, local) }
                        },
                        onTap = { pos ->
                            val offset = layout?.articleOffsetAt(pos) ?: return@detectTapGestures
                            val link = text.getStringAnnotations(ARTICLE_LINK, offset, offset + 1).firstOrNull()
                            if (link != null) {
                                runCatching { uriHandler.openUri(link.item) }
                            } else {
                                display.sentenceAt(offset)?.let { (sentence, local) -> click(sentence, local) }
                            }
                        },
                    )
                }
                .drawBehind {
                    if (paragraphViewItem.isQuote) {
                        drawLine(colors.onSurface.copy(alpha = 0.24f), Offset(-6.dp.toPx(), 0f),
                            Offset(-6.dp.toPx(), size.height), strokeWidth = 2.dp.toPx())
                    }
                    val result = layout ?: return@drawBehind
                    text.getStringAnnotations(0, text.length)
                        .filter { it.tag != ARTICLE_LINK && it.end <= result.layoutInput.text.length }
                        .forEach { drawAnnotation(it, result, colors, isDarkTheme, density) }
                },
            fontSize = ArticleFontSize,
            lineHeight = 1.5.em,
            style = LocalAppTypography.current.wordDefinition.copy(
                lineHeightStyle = LineHeightStyle(
                    alignment = LineHeightStyle.Alignment.Bottom,
                    trim = LineHeightStyle.Trim.None
                )
            ),
            onTextLayout = { layout = it },
        )
    }
}

private fun TextLayoutResult.articleOffsetAt(position: Offset): Int? {
    if (position.y < 0 || position.y >= size.height) return null
    val line = getLineForVerticalPosition(position.y)
    if (position.x < getLineLeft(line) || position.x > getLineRight(line)) return null
    val offset = getOffsetForPosition(position)
    if (offset > 0 && getBoundingBox(offset - 1).contains(position)) return offset - 1
    return offset.takeIf { it < layoutInput.text.length }
}

private fun AnnotatedString.Builder.addAnnotation(annotation: ArticleAnnotation, start: Int, end: Int) {
    val (tag, value) = when (annotation) {
        is ArticleAnnotation.LearnProgress -> ROUNDED_ANNOTATION_PROGRESS_VALUE to annotation.learnLevel.toString()
        is ArticleAnnotation.PartOfSpeech -> ROUNDED_ANNOTATION_PART_OF_SPEECH_VALUE to annotation.partOfSpeech.name
        is ArticleAnnotation.Phrase -> ROUNDED_ANNOTATION_PHRASE_VALUE to annotation.phrase.name
        is ArticleAnnotation.DictWord -> ROUNDED_ANNOTATION_DICT_VALUE to annotation.dict.path.toString()
    }
    addStringAnnotation(tag, value, start, end)
}

private fun DrawScope.drawAnnotation(
    it: AnnotatedString.Range<String>,
    layoutResult: TextLayoutResult,
    colors: Colors,
    isDarkTheme: Boolean,
    density: Density
) {
    val annotationColors = it.resolveColor(colors, isDarkTheme)
    val fontHeight = articleFontHeight(density)
    val lineStart = layoutResult.getLineForOffset(it.start)
    val lineEnd = layoutResult.getLineForOffset(it.end - 1)

    val lb = layoutResult.getLineBottom(lineStart)
    val lt = lb - fontHeight // as we use LineHeightStyle.Alignment.Bottom we can calculate the top this way
    val bgOffset = 2.dp.toPx()
    val topBgOffset = bgOffset + 2.dp.toPx() // add extra top offset to make text looking vertically aligned inside of an annotation
    val cornerRadius = 4.dp.toPx()

    if (lineStart != lineEnd) {
        // left part
        val leftPartLl = layoutResult.getHorizontalPosition(it.start, true)
        val leftPartLr = layoutResult.getLineRight(lineStart)
        val leftRect = Rect(leftPartLl - bgOffset, lt - topBgOffset, leftPartLr + bgOffset, lb + bgOffset)
        drawAnnotationPart(leftRect, cornerRadius, isLeftPart = true, annotationColors)

        // right part
        val rightPartLb = layoutResult.getLineBottom(lineEnd)
        val rightPartLt = rightPartLb - fontHeight
        val rightPartLl = layoutResult.getLineLeft(lineEnd)
        val rightPartLr = layoutResult.getHorizontalPosition(it.end, true)
        val rightRect = Rect(rightPartLl - bgOffset, rightPartLt - topBgOffset, rightPartLr + bgOffset, rightPartLb + bgOffset)
        drawAnnotationPart(rightRect, cornerRadius, isLeftPart = false, annotationColors)

    } else {
        val ll = layoutResult.getHorizontalPosition(it.start, true)
        val lr = layoutResult.getHorizontalPosition(it.end, true)

        annotationColors.bgColor?.let {
            drawRoundRect(
                color = it,
                topLeft = Offset(ll, lt).minus(Offset(bgOffset, topBgOffset)),
                size = Size(lr - ll + 2 * bgOffset, lb - lt  + topBgOffset + bgOffset),
                cornerRadius = CornerRadius(cornerRadius, cornerRadius),
                style = Fill
            )
        }

        annotationColors.strokeColor?.let {
            drawRoundRect(
                color = it,
                topLeft = Offset(ll, lt).minus(Offset(bgOffset, topBgOffset)),
                size = Size(lr - ll + 2 * bgOffset, lb - lt + topBgOffset + bgOffset),
                cornerRadius = CornerRadius(cornerRadius, cornerRadius),
                style = Stroke(
                    width = 1.dp.toPx()
                )
            )
        }
    }
}

private fun DrawScope.drawAnnotationPart(
    rect: Rect,
    cornerRadius: Float,
    isLeftPart: Boolean,
    annotationColors: AnnotationColors
) {
    val path = buildRoundRectPath(
        rect,
        topLeftRadius = if (isLeftPart) cornerRadius else 0f,
        bottomLeftRadius = if (isLeftPart) cornerRadius else 0f,
        topRightRadius = if (!isLeftPart) cornerRadius else 0f,
        bottomRightRadius = if (!isLeftPart) cornerRadius else 0f
    )
    annotationColors.bgColor?.let {
        drawPath(
            path = path,
            color = it,
            style = Fill
        )
    }
    annotationColors.strokeColor?.let {
        drawPath(
            path = path,
            color = it,
            style = Stroke(
                width = 1.dp.toPx()
            )
        )
    }
}

private fun buildRoundRectPath(
    rect: Rect,
    topLeftRadius: Float = 0.0f,
    topRightRadius: Float = 0.0f,
    bottomLeftRadius: Float = 0.0f,
    bottomRightRadius: Float = 0.0f
): Path {
    val path = Path()
    path.moveTo(rect.left + topLeftRadius ,rect.top);
    path.lineTo(rect.right - topRightRadius,rect.top);
    path.quadraticBezierTo(rect.right, rect.top, rect.right, rect.top + topRightRadius);
    path.lineTo(rect.right, rect.bottom - bottomRightRadius)
    path.quadraticBezierTo(rect.right, rect.bottom, rect.right - bottomRightRadius, rect.bottom)
    path.lineTo(rect.left + bottomLeftRadius, rect.bottom)
    path.quadraticBezierTo(rect.left, rect.bottom, rect.left, rect.bottom - bottomLeftRadius)
    path.lineTo(rect.left, rect.top + topLeftRadius)
    path.quadraticBezierTo(rect.left, rect.top, rect.left + topLeftRadius, rect.top)
    path.close()

    return path
}

private fun AnnotatedString.Range<String>.resolveColor(
    colors: Colors,
    isDarkTheme: Boolean
): AnnotationColors {
    return when(tag) {
        ROUNDED_ANNOTATION_PROGRESS_VALUE -> progressAnnotationColors(colors, item.toIntOrNull() ?: 0)
        ROUNDED_ANNOTATION_PART_OF_SPEECH_VALUE ->
            PartOfSpeechToColorMap[partOfSpeechEnum(item)] ?: AnnotationColors(null)
        ROUNDED_ANNOTATION_PHRASE_VALUE ->
            PhraseTypeToColorMap[chunkEnum(item)] ?: AnnotationColors(null)
        ROUNDED_ANNOTATION_DICT_VALUE ->
            if (isDarkTheme) {
                AnnotationColors(Color(0xB4AE61BB))
            } else {
                AnnotationColors(Color(0xB44C0A57))
            }
        else -> AnnotationColors(null)
    }
}

fun textHighlightBackgroundColor(annotation: ArticleAnnotation, colors: Colors): Color? = when (annotation) {
    is ArticleAnnotation.LearnProgress -> progressAnnotationColors(colors, annotation.learnLevel).bgColor
    is ArticleAnnotation.PartOfSpeech -> PartOfSpeechToColorMap[annotation.partOfSpeech]?.bgColor
    is ArticleAnnotation.Phrase -> PhraseTypeToColorMap[annotation.phrase]?.bgColor
    is ArticleAnnotation.DictWord -> null
}

private fun progressAnnotationColors(colors: Colors, learnLevel: Int) =
    AnnotationColors(colors.secondary, (0.1f + learnLevel * 0.1f).coerceIn(0f, 1f))

private val PartOfSpeechToColorMap = mapOf(
    WordTeacherWord.PartOfSpeech.Noun to AnnotationColors(Color(0xFFCE00F1)),
    WordTeacherWord.PartOfSpeech.Verb to AnnotationColors(Color(0xFFD8302B)),
    WordTeacherWord.PartOfSpeech.Adjective to AnnotationColors(Color(0xFF584383)),
    WordTeacherWord.PartOfSpeech.Adverb to AnnotationColors(Color(0xFFE06F1F)),
    WordTeacherWord.PartOfSpeech.Pronoun to AnnotationColors(Color(0xFFDF3E6D)),
    WordTeacherWord.PartOfSpeech.Preposition to AnnotationColors(Color(0xFFEDD32F)),
    WordTeacherWord.PartOfSpeech.Conjunction to AnnotationColors(Color(0xFF309449)),
    WordTeacherWord.PartOfSpeech.Interjection to AnnotationColors(Color(0xFF98F0AE)),
    WordTeacherWord.PartOfSpeech.Abbreviation to AnnotationColors(Color(0xFFBEAE13)),
    WordTeacherWord.PartOfSpeech.Exclamation to AnnotationColors(Color(0xFFE40202)),
    WordTeacherWord.PartOfSpeech.Determiner to AnnotationColors(Color(0xFF14E2B9)),
    WordTeacherWord.PartOfSpeech.Undefined to AnnotationColors(Color(0xFF5F5D5D)),
)

private val PhraseTypeToColorMap = mapOf(
    ChunkType.NP to AnnotationColors(Color(0xFFE0B6E7)),
    ChunkType.VP to AnnotationColors(Color(0xFF5D70E2)),
    ChunkType.PP to AnnotationColors(Color(0xFF81CE80)),
    ChunkType.ADJP to AnnotationColors(Color(0xFFECC13D)),
    ChunkType.ADVP to AnnotationColors(Color(0xFFF33119)),
    ChunkType.X to AnnotationColors(Color(0xFF5E0A0A)),
)

private class AnnotationColors(
    inputColor: Color?,
    alpha: Float = 0.2f
) {
    val bgColor: Color? = inputColor?.copy(alpha = alpha)
    val strokeColor: Color? = inputColor
}

private fun articleFontHeight(density: Density): Float {
    return with(density) {ArticleFontSize.value.sp.toPx()}
}

private const val ARTICLE_LINK = "article_link"
private const val ROUNDED_ANNOTATION_PROGRESS_VALUE = "progress_value"
private const val ROUNDED_ANNOTATION_PART_OF_SPEECH_VALUE = "part_of_speech_value"
private const val ROUNDED_ANNOTATION_PHRASE_VALUE = "phrase_value"
private const val ROUNDED_ANNOTATION_DICT_VALUE = "dict_value"

private val ArticleFontSize = TextUnit(16f, TextUnitType.Sp)
