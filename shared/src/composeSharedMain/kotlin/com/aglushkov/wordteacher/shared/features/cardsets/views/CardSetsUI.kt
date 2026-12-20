package com.aglushkov.wordteacher.shared.features.cardsets.views

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.aglushkov.wordteacher.shared.compose.LocalExtendedColors
import com.aglushkov.wordteacher.shared.compose.applyBlurMaskFilter
import com.aglushkov.wordteacher.shared.features.cardsets.vm.CardSetViewItem
import com.aglushkov.wordteacher.shared.features.cardsets.vm.CardSetsVM
import com.aglushkov.wordteacher.shared.features.cardsets.vm.CreateCardSetViewItem
import com.aglushkov.wordteacher.shared.features.cardsets.vm.RemoteCardSetViewItem
import com.aglushkov.wordteacher.shared.features.cardsets.vm.SectionPartType
import com.aglushkov.wordteacher.shared.features.cardsets.vm.SectionViewItem
import com.aglushkov.wordteacher.shared.features.cardsets.vm.UpdateText
import com.aglushkov.wordteacher.shared.features.dashboard.vm.HintViewItem
import com.aglushkov.wordteacher.shared.general.BackHandler
import com.aglushkov.wordteacher.shared.general.LocalDimens
import com.aglushkov.wordteacher.shared.general.LocalDimensWord
import com.aglushkov.wordteacher.shared.general.item.BaseViewItem
import com.aglushkov.wordteacher.shared.general.resource.isLoaded
import com.aglushkov.wordteacher.shared.general.resource.isLoadedAndNotEmpty
import com.aglushkov.wordteacher.shared.general.resource.onData
import com.aglushkov.wordteacher.shared.general.resources.resolve
import com.aglushkov.wordteacher.shared.general.views.*
import com.aglushkov.wordteacher.shared.model.CardSetTag
import wordteacher.shared.generated.resources.Res
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import org.jetbrains.compose.resources.painterResource
import wordteacher.shared.generated.resources.arrow_back_24
import wordteacher.shared.generated.resources.start_learning_24

@Composable
fun CardSetsUI(
    vm: CardSetsVM,
    modifier: Modifier = Modifier,
    onBackHandler: (() -> Unit)? = null,
) {
    val coroutineScope = rememberCoroutineScope()
    val cardSets by vm.cardSets.collectAsState()
    val searchCardSets by vm.searchCardSets.collectAsState()
    val searchTags by vm.searchTags.collectAsState()

    val uiState by vm.uiStateFlow.collectAsState()
    val searchTextState = rememberTextFieldState(vm.state.searchQuery.orEmpty())
    val newCardSetState by remember { mutableStateOf(TextFieldCellStateImpl { uiState.newCardSetText }) }
    val focusManager = LocalFocusManager.current
    val focusRequester = remember { FocusRequester() }

    LaunchedEffect("events") {
        vm.eventFlow.collect {
            it.onEach {
                if (it is UpdateText && searchTextState.text.toString() != it.text) {
                    searchTextState.setTextAndPlaceCursorAtEnd(it.text)
                }
                it.markAsHandled()
            }
            vm.onEventsHandled()
        }
    }

    LaunchedEffect(searchTextState) {
        snapshotFlow { searchTextState.text }
            .drop(1)
            .collectLatest { text ->
                vm.onSearchTextChanged(text.toString())
                if (text.isEmpty()) {
                    vm.onSearchClosed()
                }
            }
    }

    BackHandler(enabled = uiState.needShowSearch) {
        coroutineScope.launch {
            vm.onSearchClosed()
            focusManager.clearFocus()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(color = MaterialTheme.colors.background),
    ) {
        Column{
            CustomTopAppBar {
                onBackHandler?.let { onBackHandler ->
                    IconButton(
                        onClick = { onBackHandler() }
                    ) {
                        Icon(
                            painter = painterResource(Res.drawable.arrow_back_24),
                            contentDescription = null,
                            tint = LocalContentColor.current
                        )
                    }
                }

                SearchView(
                    modifier = Modifier.weight(1.0f),
                    searchTextState,
                    focusRequester = run {
                        val event = uiState.focusEvent
                        if (event is CardSetsVM.FocusEvent && event.type == CardSetsVM.ElementType.Search) {
                            focusRequester
                        } else {
                            null
                        }
                    },
                    onFocusChanged = {
                        vm.onSearchFocusChanged(it.isFocused)
                    }
                ) {
                    if (uiState.searchQuery?.isEmpty() == true) {
                        //vm.onSearchClosed()
                        focusManager.clearFocus()
                    } else {
                        vm.onSearch(uiState.searchQuery.orEmpty())
                    }
                }
                if (vm.availableFeatures.canImportCardSetFromJson) {
                    AddIcon {
                        vm.onJsonImportClicked()
                    }
                }
            }

            // search result
            if (uiState.needShowSearch) {
                val data = searchCardSets.data()
                if (searchCardSets.isLoadedAndNotEmpty() && data != null) {
                    LazyColumn(
                        modifier = Modifier.windowInsetsHorizontalPadding(),
                        contentPadding = PaddingValues(bottom = 100.dp)
                    ) {
                        items(
                            data,
                            key = { it.id }
                        ) { item ->
                            ShowSearchCardSets(item, vm)
                        }
                    }
                } else if (!searchCardSets.isUninitialized()) {
                    LoadingStatusView(
                        resource = searchCardSets,
                        loadingText = null,
                        errorText = vm.getErrorText().resolve(),
                        emptyText = vm.getEmptySearchText().resolve(),
                    ) {
                        vm.onTryAgainSearchClicked()
                    }
                // show tags
                } else if (uiState.needShowCardSetTags) {
                    searchTags.onData {
                        ShowCardSetTags(it, vm)
                    }
                }
            } else {
                // local cardsets
                val data = cardSets.data()
                if (cardSets.isLoaded() && data != null) {
//                    if (data.size == 1 && LocalIsDebug.current) {
//                        importDBButton()
//                    }

                    LazyColumn(
                        modifier = Modifier.windowInsetsHorizontalPadding(),
                        contentPadding = PaddingValues(bottom = 100.dp)
                    ) {
                        items(
                            data,
                            key = { it.id }
                        ) { item ->
                            CardSetsViewItem(item, vm, newCardSetState)
                        }
                    }
                } else {
                    LoadingStatusView(
                        resource = cardSets,
                        loadingText = null,
                        errorText = vm.getErrorText().resolve(),
                    ) {
                        vm.onTryAgainClicked()
                    }
                }
            }
        }

        if (!uiState.needShowSearch) {
            Box(
                modifier = Modifier.matchParentSize().windowInsetsHorizontalPadding(),
                contentAlignment = Alignment.BottomEnd
            ) {
                FloatingActionButton(
                    onClick = { vm.onStartLearningClicked() },
                    modifier = Modifier.padding(LocalDimensWord.current.articleHorizontalPadding)
                ) {
                    Icon(
                        painter = painterResource(Res.drawable.start_learning_24),
                        contentDescription = null
                    )
                }
            }
        }
    }

    if (uiState.focusEvent != null) {
        LaunchedEffect("focusEvent") {
            focusRequester.requestFocus()
            vm.onFocusEventHandled()
        }
    }
}

@Composable
private fun ShowSearchCardSets(
    item: BaseViewItem<*>,
    vm: CardSetsVM
) {
    when (item) {
        is RemoteCardSetViewItem -> {
            CardSetSearchItemView(
                item,
                onClick = { vm.onSearchCardSetClicked(item) },
                onAdded = { vm.onSearchCardSetAddClicked(item) }
            )
        }
        else -> {
            Text(
                text = "unknown item $item"
            )
        }
    }
}

@OptIn(ExperimentalMaterialApi::class)
@Composable
private fun ShowCardSetTags(
    tags: List<CardSetTag>,
    vm: CardSetsVM,
) {
    Box(
        modifier = Modifier.fillMaxWidth()
            .fillMaxHeight()
            .windowInsetsHorizontalPadding()
            .verticalScroll(rememberScrollState())
    ) {
        FlowRow(
            Modifier.padding(LocalDimens.current.contentPadding)
        ) {
            tags.onEach {
                Chip(
                    onClick = {
                        vm.onCardSetTagClicked(it)
                    },
                    modifier = Modifier.padding(end = 4.dp)
                ) {
                    Text(
                        text = it.name + " • " + it.count
                    )
                }
            }
        }
    }
}

@Composable
private fun CardSetsViewItem(
    item: BaseViewItem<*>,
    vm: CardSetsVM,
    newCardSetState: TextFieldCellState,
) = when (item) {
    is CreateCardSetViewItem -> TextFieldCellView(
        placeholder = item.placeholder.resolve(),
        textFieldValue = newCardSetState.rememberTextFieldValueState(),
        focusRequester = newCardSetState.focusRequester,
        onTextChanged = {
            newCardSetState.updateTextFieldValue(it)  // update UI text field state
            vm.onNewCardSetTextChange(it.text) // update VM text state
        },
        onCreated = {
            vm.onCardSetAdded(it)
        }
    )
    is SectionViewItem -> ListSectionCell(
        item.name.resolve(),
        Modifier.padding(
            top = if (item.isTop) 0.dp else 16.dp
        )
    )
    is CardSetViewItem -> CardSetWithTotalProgressItemView(
        item,
        onClick = { vm.onCardSetClicked(item) },
        onStartLearningClick = { vm.onCardSetStartLearningClicked(item) },
        onDeleted = { vm.onCardSetRemoved(item) }
    )
    is HintViewItem -> {
        SectionPart(sectionPartType = item.sectionPartType) {
            HintView(
                hintType = item.firstItem(),
                contentPadding = PaddingValues(
                    top = LocalDimens.current.contentPadding,
                    start = LocalDimens.current.contentPadding,
                    end = LocalDimens.current.contentPadding,
                ),
                onHidden = { vm.onHintClicked(item.firstItem()) }
            )
        }
    }
    else -> {
        Text(
            text = "unknown item $item"
        )
    }
}

@Composable
fun CardSetWithTotalProgressItemView(
    item: CardSetViewItem,
    onClick: () -> Unit = {},
    onStartLearningClick: () -> Unit = {},
    onDeleted: () -> Unit = {}
) {
    DeletableCell(
        Modifier,
        stateKey = item.id,
        enabled = true,
        onClick,
        onDeleted
    ) {
        CardSetWithTotalProgressItemView(
            Modifier,
            item,
            onStartLearningClick,
        )
    }
}

@Composable
fun CardSetWithTotalProgressItemView(
    modifier: Modifier = Modifier,
    item: CardSetViewItem,
    onStartLearningClick: () -> Unit = {},
) {
    CardSetItemView(
        modifier = modifier,
        item = item,
        subtitlePrefix = { size: Int ->
            if (item.readyToLearnProgress >= 1.0f) {
                "$size words:"
            } else if (size > 0) {
                "$size ready words:"
            } else {
                "Empty"
            }
        },
        trailing = {
            if (item.readyToLearnProgress < 1.0f && item.terms.isNotEmpty()) {
                val side = 40.dp
                Box(
                    modifier = Modifier.size(side, side)
                ) {
                    CircularProgressIndicator(
                        progress = 1.0f,
                        modifier = Modifier.padding(5.dp),
                        color = Color.LightGray.copy(alpha = 0.2f)
                    )
                    CircularProgressIndicator(
                        progress = item.totalProgress,
                        modifier = Modifier.padding(5.dp),
                    )
                    StartLearningButton(
                        modifier = Modifier.clickable {
                            onStartLearningClick()
                        }
                    )
                }
            }
        }
    )
}

@Composable
fun CardSetItemView(
    modifier: Modifier = Modifier,
    item: CardSetViewItem,
    isPremium: Boolean = false,
    subtitlePrefix: (Int) -> String = { size: Int ->
        if (size > 0) {
            "$size ready words:"
        } else {
            "Empty"
        }
    },
    trailing: @Composable (CardSetViewItem) -> Unit
) {
    SectionPart(
        modifier = modifier,
        sectionPartType = item.sectionPartType,
        withTopDivider = !item.sectionPartType.isNone(),
        isPrimary = isPremium
    ) {
        CustomTextListItem(
            title = item.name,
            subtitle = if (item.terms.isNotEmpty()) {
                "${subtitlePrefix(item.terms.size)} ${item.terms.joinToString()}"
            } else {
                subtitlePrefix(0)
            },
            trailing = {
                trailing(item)
            },
            contentPadding = CustomTextListItemVerticalPaddings(),
        )
    }
}

@Composable
fun SectionPart(
    modifier: Modifier = Modifier,
    sectionPartType: SectionPartType,
    padding: PaddingValues = PaddingValues(
        horizontal = LocalDimens.current.contentPadding
    ),
    inSectionPadding: PaddingValues = PaddingValues(
        horizontal = LocalDimens.current.sectionPadding
    ),
    isPrimary: Boolean = false,
    withShadow: Boolean = isPrimary,
    strokeWidth: Dp = 1.dp,
    cornerRadius: Dp = 12.dp,
    withTopDivider: Boolean = false,
    content: @Composable BoxScope.() -> Unit
) {
    val borderColor = if (isPrimary) {
        LocalExtendedColors.current.sectionBorderPrimary
    } else {
        LocalExtendedColors.current.sectionBorder
    }
    SectionPart(
        modifier,
        sectionPartType,
        padding,
        inSectionPadding,
        background = if (isPrimary) {
            LocalExtendedColors.current.sectionBackgroundPrimary
        } else {
            LocalExtendedColors.current.sectionBackground
        },
        borderColor = borderColor,
        strokeWidth,
        cornerRadius,
        dividerColor = if (withTopDivider) {
            borderColor
        } else {
            null
        },
        withShadow = withShadow,
        content = content,
    )
}

@Composable
private fun SectionPart(
    modifier: Modifier = Modifier,
    sectionPartType: SectionPartType,
    padding: PaddingValues = PaddingValues(
        horizontal = LocalDimens.current.contentPadding
    ),
    inSectionPadding: PaddingValues = PaddingValues(
        horizontal = LocalDimens.current.sectionPadding
    ),
    background: Color = LocalExtendedColors.current.sectionBackground,
    borderColor: Color = LocalExtendedColors.current.sectionBorder,
    strokeWidth: Dp = 1.dp,
    cornerRadius: Dp = 12.dp,
    dividerColor: Color? = null,
    dividerPadding: Dp = LocalDimens.current.halfOfContentPadding,
    withShadow: Boolean = false,
    content: @Composable BoxScope.() -> Unit
) {
    val shape = rememberSectionItemShape(sectionPartType, cornerRadius)
    Box(
        modifier.let {
            if (sectionPartType != SectionPartType.SectionPartNone) {
                it.padding(paddingValues = padding)
//                    .run {
//                        if (withShadow) {
//                            drawWithCache {
//                                val blurPx = 4.dp.toPx()
//                                val offsetYPx = 2.dp.toPx()
//                                val outline = shape.createOutline(size, layoutDirection, this)
//                                val paint = Paint().apply {
//                                    applyBlurMaskFilter(
//                                        blurPx
//                                    )
//                                }
//
//                                // Clip only the upward shadow bleed on Middle/Bottom items when offsetY < blurPx
//                                //val clipTop = if (sectionPartType == SectionPartType.SectionPartTop /*|| sectionPartType == SectionPartType.SectionPartMiddle*/) -blurPx * 2 else 0f
//                                onDrawBehind {
//                                    drawIntoCanvas { canvas ->
//                                        canvas.save()
//                                        canvas.clipRect(
//                                            left = -blurPx * 2,
//                                            top = 0.0f,
//                                            right = size.width + blurPx * 2,
//                                            bottom = size.height + blurPx * 2
//                                        )
//                                        canvas.translate(0f, offsetYPx)
//                                        canvas.drawOutline(outline, paint)
//                                        canvas.restore()
//                                    }
//                                }
//                            }
//                        } else {
//                            this
//                        }
//                    }
                    .let {
                        if (sectionPartType == SectionPartType.SectionPartTop) {
                            it.topRoundedShadowAndBorder(cornerRadius)
                        } else if (sectionPartType == SectionPartType.SectionPartBottom) {
                            it.bottomRoundedShadowAndBorder(cornerRadius)
                        } else {
                            it.horizontalShadowAndBorder()
                        }
                    }
                    .background(background, shape)
//                    .run {
//                        when(sectionPartType) {
//                            SectionPartType.SectionPartTop -> topRoundedBorder(
//                                strokeWidth = strokeWidth,
//                                color = borderColor,
//                                topCornerRadius = cornerRadius
//                            )
//                            SectionPartType.SectionPartBottom -> bottomRoundedBorder(
//                                strokeWidth = strokeWidth,
//                                color = borderColor,
//                                bottomCornerRadius = cornerRadius,
//                            )
//                            SectionPartType.SectionPartMiddle -> borderWithoutHorizontal(
//                                strokeWidth = strokeWidth,
//                                color = borderColor,
//                            )
//                        }
//                    }
                    // divider
//                    .run {
//                        dividerColor?.let { color ->
//                            drawWithContent {
//                                drawContent()
//
//                                if (sectionPartType == SectionPartType.SectionPartBottom || sectionPartType == SectionPartType.SectionPartMiddle) {
//                                    val strokeWidth = 1.dp.toPx()
//                                    drawLine(
//                                        color = color,
//                                        start = Offset(dividerPadding.toPx(), strokeWidth / 2f),
//                                        end = Offset(size.width - 2*dividerPadding.toPx(), strokeWidth / 2f),
//                                        strokeWidth = strokeWidth
//                                    )
//                                }
//                            }
//                        } ?: this
//                    }
                    .padding(paddingValues = inSectionPadding)
            } else {
                it.padding(padding)
            }
        },
        content = content
    )
}

fun Modifier.topRoundedShadowAndBorder(
    cornerRadius: Dp,
    shadowSize: Dp = 4.dp,
    shadowColor: Color = Color.Black.copy(alpha = 0.14f),
    borderWidth: Dp = 1.dp,
    borderColor: Color = Color.LightGray,
    drawBottomBorder: Boolean = false
): Modifier = this.drawWithCache {
    val r = cornerRadius.toPx().coerceAtMost(minOf(size.width / 2f, size.height))
    val s = shadowSize.toPx()
    val strokePx = borderWidth.toPx()
    val edgeColors = listOf(shadowColor, Color.Transparent)

    // 1. Cache Shadow Brushes (Top, Left, Right edges + Top rounded corners only)
    val shadowData = if (s > 0f) {
        val stopRatio = r / (r + s)
        val cornerStops = arrayOf(0f to shadowColor, stopRatio to shadowColor, 1f to Color.Transparent)
        val sideHeight = (size.height - r).coerceAtLeast(0f)

        object {
            val topBrush = Brush.verticalGradient(edgeColors, startY = 0f, endY = -s)
            val topSize = Size((size.width - 2 * r).coerceAtLeast(0f), s)

            val leftBrush = Brush.horizontalGradient(edgeColors, startX = 0f, endX = -s)
            val rightBrush = Brush.horizontalGradient(edgeColors, startX = size.width, endX = size.width + s)
            val sideSize = Size(s, sideHeight)

            val topLeftBrush = Brush.radialGradient(
                colorStops = cornerStops,
                center = Offset(r, r),
                radius = r + s
            )
            val topRightBrush = Brush.radialGradient(
                colorStops = cornerStops,
                center = Offset(size.width - r, r),
                radius = r + s
            )
            val cornerSize = Size(r + s, r + s)
        }
    } else null

    // 2. Cache Border Path & Stroke
    val borderStroke = if (strokePx > 0f) Stroke(width = strokePx) else null
    val borderPath = if (strokePx > 0f) {
        val half = strokePx / 2f
        val innerR = (r - half).coerceAtLeast(0f)
        Path().apply {
            if (drawBottomBorder) {
                addRoundRect(
                    RoundRect(
                        left = half,
                        top = half,
                        right = size.width - half,
                        bottom = size.height - half,
                        topLeftCornerRadius = CornerRadius(innerR),
                        topRightCornerRadius = CornerRadius(innerR),
                        bottomLeftCornerRadius = CornerRadius.Zero,
                        bottomRightCornerRadius = CornerRadius.Zero
                    )
                )
            } else {
                // Inverted U-shaped path: Bottom-Left -> Top-Left arc -> Top -> Top-Right arc -> Bottom-Right
                moveTo(half, size.height)
                lineTo(half, r)
                if (innerR > 0f) {
                    arcTo(
                        rect = Rect(half, half, 2 * r - half, 2 * r - half),
                        startAngleDegrees = 180f,
                        sweepAngleDegrees = 90f,
                        forceMoveTo = false
                    )
                } else {
                    lineTo(half, half)
                }
                lineTo(size.width - r, half)
                if (innerR > 0f) {
                    arcTo(
                        rect = Rect(size.width - 2 * r + half, half, size.width - half, 2 * r - half),
                        startAngleDegrees = 270f,
                        sweepAngleDegrees = 90f,
                        forceMoveTo = false
                    )
                } else {
                    lineTo(size.width - half, half)
                }
                lineTo(size.width - half, size.height)
            }
        }
    } else null

    onDrawWithContent {
        // Step A: Draw outer shadow behind background (top, left, right only)
        shadowData?.apply {
            drawRect(topBrush, Offset(r, -s), topSize)
            drawRect(leftBrush, Offset(-s, r), sideSize)
            drawRect(rightBrush, Offset(size.width, r), sideSize)
            drawRect(topLeftBrush, Offset(-s, -s), cornerSize)
            drawRect(topRightBrush, Offset(size.width - r, -s), cornerSize)
        }

        // Step B: Draw background and composable content
        drawContent()

        // Step C: Draw border on top
        if (borderPath != null && borderStroke != null) {
            drawPath(path = borderPath, color = borderColor, style = borderStroke)
        }
    }
}

fun Modifier.horizontalShadowAndBorder(
    shadowSize: Dp = 4.dp,
    shadowColor: Color = Color.Black.copy(alpha = 0.14f),
    borderWidth: Dp = 1.dp,
    borderColor: Color = Color.LightGray
): Modifier = this.drawWithCache {
    val s = shadowSize.toPx()
    val strokePx = borderWidth.toPx()
    val edgeColors = listOf(shadowColor, Color.Transparent)

    // 1. Cache Left & Right Shadow Brushes
    val leftBrush = if (s > 0f) Brush.horizontalGradient(edgeColors, startX = 0f, endX = -s) else null
    val rightBrush = if (s > 0f) Brush.horizontalGradient(edgeColors, startX = size.width, endX = size.width + s) else null
    val sideSize = Size(s, size.height)

    // 2. Precompute inset X coordinates for crisp vertical borders
    val halfStroke = strokePx / 2f
    val leftBorderX = halfStroke
    val rightBorderX = size.width - halfStroke

    onDrawWithContent {
        // Step A: Draw left & right outer shadows behind background
        if (leftBrush != null && rightBrush != null) {
            drawRect(brush = leftBrush, topLeft = Offset(-s, 0f), size = sideSize)
            drawRect(brush = rightBrush, topLeft = Offset(size.width, 0f), size = sideSize)
        }

        // Step B: Draw background and composable content
        drawContent()

        // Step C: Draw left & right borders on top
        if (strokePx > 0f) {
            drawLine(
                color = borderColor,
                start = Offset(leftBorderX, 0f),
                end = Offset(leftBorderX, size.height),
                strokeWidth = strokePx
            )
            drawLine(
                color = borderColor,
                start = Offset(rightBorderX, 0f),
                end = Offset(rightBorderX, size.height),
                strokeWidth = strokePx
            )
        }
    }
}

fun Modifier.bottomRoundedShadowAndBorder(
    cornerRadius: Dp,
    shadowSize: Dp = 4.dp,
    shadowColor: Color = Color.Black.copy(alpha = 0.14f),
    borderWidth: Dp = 1.dp,
    borderColor: Color = Color.LightGray,
    drawTopBorder: Boolean = false
): Modifier = this.drawWithCache {
    val r = cornerRadius.toPx().coerceAtMost(minOf(size.width / 2f, size.height))
    val s = shadowSize.toPx()
    val strokePx = borderWidth.toPx()
    val edgeColors = listOf(shadowColor, Color.Transparent)

    // 1. Cache Shadow Brushes (Left, Right, Bottom edges + Bottom rounded corners)
    val shadowData = if (s > 0f) {
        val stopRatio = r / (r + s)
        val cornerStops = arrayOf(0f to shadowColor, stopRatio to shadowColor, 1f to Color.Transparent)
        val sideHeight = (size.height - r).coerceAtLeast(0f)

        object {
            val bottomBrush = Brush.verticalGradient(edgeColors, startY = size.height, endY = size.height + s)
            val bottomSize = Size((size.width - 2 * r).coerceAtLeast(0f), s)

            val leftBrush = Brush.horizontalGradient(edgeColors, startX = 0f, endX = -s)
            val rightBrush = Brush.horizontalGradient(edgeColors, startX = size.width, endX = size.width + s)
            val sideSize = Size(s, sideHeight)

            val bottomLeftBrush = Brush.radialGradient(
                colorStops = cornerStops,
                center = Offset(r, size.height - r),
                radius = r + s
            )
            val bottomRightBrush = Brush.radialGradient(
                colorStops = cornerStops,
                center = Offset(size.width - r, size.height - r),
                radius = r + s
            )
            val cornerSize = Size(r + s, r + s)
        }
    } else null

    // 2. Cache Border Path & Stroke
    val borderStroke = if (strokePx > 0f) Stroke(width = strokePx) else null
    val borderPath = if (strokePx > 0f) {
        val half = strokePx / 2f
        val innerR = (r - half).coerceAtLeast(0f)
        Path().apply {
            if (drawTopBorder) {
                addRoundRect(
                    RoundRect(
                        left = half,
                        top = half,
                        right = size.width - half,
                        bottom = size.height - half,
                        topLeftCornerRadius = CornerRadius.Zero,
                        topRightCornerRadius = CornerRadius.Zero,
                        bottomLeftCornerRadius = CornerRadius(innerR),
                        bottomRightCornerRadius = CornerRadius(innerR)
                    )
                )
            } else {
                // U-shaped path: Left -> Bottom-Left arc -> Bottom -> Bottom-Right arc -> Right
                moveTo(half, 0f)
                lineTo(half, size.height - r)
                if (innerR > 0f) {
                    arcTo(
                        rect = Rect(half, size.height - 2 * r + half, 2 * r - half, size.height - half),
                        startAngleDegrees = 180f,
                        sweepAngleDegrees = -90f,
                        forceMoveTo = false
                    )
                } else {
                    lineTo(half, size.height - half)
                }
                lineTo(size.width - r, size.height - half)
                if (innerR > 0f) {
                    arcTo(
                        rect = Rect(size.width - 2 * r + half, size.height - 2 * r + half, size.width - half, size.height - half),
                        startAngleDegrees = 90f,
                        sweepAngleDegrees = -90f,
                        forceMoveTo = false
                    )
                } else {
                    lineTo(size.width - half, size.height - half)
                }
                lineTo(size.width - half, 0f)
            }
        }
    } else null

    onDrawWithContent {
        // Step A: Draw outer shadow behind background
        shadowData?.apply {
            drawRect(bottomBrush, Offset(r, size.height), bottomSize)
            drawRect(leftBrush, Offset(-s, 0f), sideSize)
            drawRect(rightBrush, Offset(size.width, 0f), sideSize)
            drawRect(bottomLeftBrush, Offset(-s, size.height - r), cornerSize)
            drawRect(bottomRightBrush, Offset(size.width - r, size.height - r), cornerSize)
        }

        // Step B: Draw background and composable content
        drawContent()

        // Step C: Draw border on top
        if (borderPath != null && borderStroke != null) {
            drawPath(path = borderPath, color = borderColor, style = borderStroke)
        }
    }
}

fun rememberSectionItemShape(
    sectionType: SectionPartType,
    cornerRadius: Dp = 6.dp
): Shape {
    return when(sectionType) {
        SectionPartType.SectionPartTop -> RoundedCornerShape(topStart = cornerRadius, topEnd = cornerRadius)
        SectionPartType.SectionPartBottom -> RoundedCornerShape(bottomStart = cornerRadius, bottomEnd = cornerRadius)
        else -> RectangleShape
    }
}

fun Modifier.borderWithoutHorizontal(
    strokeWidth: Dp,
    color: Color
): Modifier = this.drawBehind {
    val strokePx = strokeWidth.toPx()
    val halfStroke = strokePx / 2f

    // Left vertical border
    drawLine(
        color = color,
        start = Offset(halfStroke, 0f),
        end = Offset(halfStroke, size.height),
        strokeWidth = strokePx
    )

    // Right vertical border
    drawLine(
        color = color,
        start = Offset(size.width - halfStroke, 0f),
        end = Offset(size.width - halfStroke, size.height),
        strokeWidth = strokePx
    )
}

fun Modifier.bottomRoundedBorder(
    strokeWidth: Dp,
    color: Color,
    bottomCornerRadius: Dp,
): Modifier = this.drawBehind {
    val strokePx = strokeWidth.toPx()
    val halfStroke = strokePx / 2f
    val radiusPx = bottomCornerRadius.toPx()
    val diameter = radiusPx * 2f

    val path = Path().apply {
        // Top-left down to start of bottom-left curve
        moveTo(halfStroke, 0f)
        lineTo(halfStroke, size.height - radiusPx)

        // Bottom-left arc
        arcTo(
            rect = Rect(
                left = halfStroke,
                top = size.height - diameter + halfStroke,
                right = diameter - halfStroke,
                bottom = size.height - halfStroke
            ),
            startAngleDegrees = 180f,
            sweepAngleDegrees = -90f,
            forceMoveTo = false
        )

        // Bottom line to start of bottom-right curve
        lineTo(size.width - radiusPx, size.height - halfStroke)

        // Bottom-right arc
        arcTo(
            rect = Rect(
                left = size.width - diameter + halfStroke,
                top = size.height - diameter + halfStroke,
                right = size.width - halfStroke,
                bottom = size.height - halfStroke
            ),
            startAngleDegrees = 90f,
            sweepAngleDegrees = -90f,
            forceMoveTo = false
        )

        // Up to top-right
        lineTo(size.width - halfStroke, 0f)
    }

    drawPath(
        path = path,
        color = color,
        style = Stroke(width = strokePx)
    )
}

private fun topRoundedPath(
    size: Size,
    strokePx: Float,
    radiusPx: Float,
): Path {
    val halfStroke = strokePx / 2f
    val diameter = radiusPx * 2f

    return Path().apply {
        // Start at bottom-left, go up to start of top-left curve
        moveTo(halfStroke, size.height)
        lineTo(halfStroke, radiusPx)

        // Top-left arc
        arcTo(
            rect = Rect(
                left = halfStroke,
                top = halfStroke,
                right = diameter - halfStroke,
                bottom = diameter - halfStroke
            ),
            startAngleDegrees = 180f,
            sweepAngleDegrees = 90f,
            forceMoveTo = false
        )

        // Top line across to start of top-right curve
        lineTo(size.width - radiusPx, halfStroke)

        // Top-right arc
        arcTo(
            rect = Rect(
                left = size.width - diameter + halfStroke,
                top = halfStroke,
                right = size.width - halfStroke,
                bottom = diameter - halfStroke
            ),
            startAngleDegrees = 270f,
            sweepAngleDegrees = 90f,
            forceMoveTo = false
        )

        // Line down to bottom-right
        lineTo(size.width - halfStroke, size.height)
    }
}

@OptIn(ExperimentalMaterialApi::class)
@Composable
fun CardSetSearchItemView(
    item: RemoteCardSetViewItem,
    onClick: () -> Unit = {},
    onAdded: (() -> Unit)? = null,
) {
    CustomTextListItem(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (item.isRead) {0.5f} else {1.0f})
            .clickable {
                onClick()
            },
        title = item.name,
        subtitle = if (item.terms.isNotEmpty()) {
            "${item.terms.size} words: " + item.terms.joinToString()
        } else {
            ""
        },
        trailing = onAdded?.let { onAdded ->
            {
                if (item.isLoading) {
                    Box(modifier = Modifier.padding(LocalDimens.current.halfOfContentPadding).size(24.dp)) {
                        CircularProgressIndicator()
                    }
                } else {
                    AddIcon(style = AddIconStyle.Medium) {
                        onAdded()
                    }
                }
            }
        }
    )
}

//@OptIn(ExperimentalAnimationApi::class, ExperimentalMaterialApi::class)
//@Preview
//@Composable
//fun CardSetTitleViewPreviews() {
//    CardSetItemView(
//        CardSetViewItem(
//            setId = 0L,
//            name = "My card set",
//            date = "Today",
//            readyToLearnProgress = 0.3f,
//            totalProgress = 0.1f,
//        )
//    )
//}

//@ExperimentalAnimationApi
//@ExperimentalMaterialApi
//@ExperimentalComposeUiApi
//@Preview
//@Composable
//fun CardSetsUIPreviewWithArticles() {
//    ComposeAppTheme {
//        CardSetsUI(
//            vm = CardSetsVM(
//                articles = Resource.Loaded(
//                    data = listOf(
//                        ArticleViewItem(1, "Article Name", "Today")
//                    )
//                )
//            )
//        )
//    }
//}

//@Composable
//fun importDBButton() {
//    val context = LocalContext.current
//    val launcher = rememberLauncherForActivityResult(contract = ActivityResultContracts.GetContent()) { result ->
//        result?.let {
//            val byteArray = ByteArray(DEFAULT_BUFFER_SIZE)
//            val importPath = context.getDatabasePath("test2").absolutePath.toPath()
//            context.contentResolver.openInputStream(result)?.buffered()?.use { stream ->
//                FileSystem.SYSTEM.write(importPath, true) {
//                    while (stream.read(byteArray) != -1) {
//                        write(byteArray)
//                    }
//                }
//            }
//
//            val dbPath = context.getDatabasePath("wt.db").absolutePath.toPath()
//            FileSystem.SYSTEM.delete(dbPath)
//            FileSystem.SYSTEM.atomicMove(importPath, dbPath)
//        }
//    }
//
//    return Column {
//        Button(onClick = {
//            launcher.launch("*/*")
//        }) {
//            Text("Import db file")
//        }
//    }
//}
