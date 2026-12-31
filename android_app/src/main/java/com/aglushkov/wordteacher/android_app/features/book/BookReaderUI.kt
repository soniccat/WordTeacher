package com.aglushkov.wordteacher.android_app.features.book

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.List
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.aglushkov.wordteacher.shared.features.article.views.TextHighlightingSettings
import com.aglushkov.wordteacher.shared.features.book.BookChunkAnnotations
import com.aglushkov.wordteacher.shared.features.book.BookChunkKey
import com.aglushkov.wordteacher.shared.features.book.BookReaderLocation
import com.aglushkov.wordteacher.shared.features.book.BookReaderVM
import com.aglushkov.wordteacher.shared.features.definitions.views.BottomSheetStates
import com.aglushkov.wordteacher.shared.features.definitions.views.DefinitionBottomSheet
import com.aglushkov.wordteacher.shared.general.resource.Resource
import com.aglushkov.wordteacher.shared.general.views.ModalSideSheet
import com.aglushkov.wordteacher.shared.general.views.SideSheetValue
import com.aglushkov.wordteacher.shared.general.views.rememberSideSheetState
import com.aglushkov.wordteacher.shared.general.views.windowInsetsRightPadding
import com.aglushkov.wordteacher.shared.model.Book
import com.aglushkov.wordteacher.shared.model.BookLocator
import com.aglushkov.wordteacher.shared.model.BookLink
import com.aglushkov.wordteacher.shared.model.BookNavigationEntry
import com.aglushkov.wordteacher.shared.model.BookNavigationKind
import com.aglushkov.wordteacher.shared.model.BookTarget
import com.aglushkov.wordteacher.shared.model.BookNavigationProvenance
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource
import wordteacher.shared.generated.resources.*

@OptIn(ExperimentalMaterialApi::class)
@Composable
fun BookReaderUI(
    vm: BookReaderVM,
    onBack: () -> Unit,
    openUrl: (String) -> Unit,
) = BoxWithConstraints(Modifier.fillMaxSize()) {
    val result by vm.book.collectAsState()
    val location by vm.location.collectAsState()
    val showDefinition by vm.showDefinition.collectAsState()
    val canReturn by vm.canReturn.collectAsState()
    val optionsSheet = rememberSideSheetState(SideSheetValue.Closed)
    val outlineSheet = rememberModalBottomSheetState(ModalBottomSheetValue.Hidden, skipHalfExpanded = true)
    val definitionSheet = rememberSwipeableState(BottomSheetStates.Collapsed)
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var textStep by rememberSaveable { mutableIntStateOf(0) }
    var visiblePosition by remember { mutableStateOf<BookLocator?>(null) }
    val book = result.data()

    val optionsVisible = !optionsSheet.isClosed || optionsSheet.targetValue == SideSheetValue.Open
    val definitionVisible = showDefinition || definitionSheet.currentValue != BottomSheetStates.Collapsed ||
        definitionSheet.targetValue != BottomSheetStates.Collapsed

    LaunchedEffect(vm, definitionSheet, showDefinition) {
        if (showDefinition) {
            if (definitionSheet.currentValue == BottomSheetStates.Collapsed) {
                // A drag can interrupt opening. Keep observing the settled sheet state.
                launch { definitionSheet.animateTo(BottomSheetStates.Expanded) }.join()
            }
            snapshotFlow { definitionSheet.currentValue }.first { it == BottomSheetStates.Collapsed }
            vm.closeDefinition()
        } else if (definitionVisible) {
            definitionSheet.animateTo(BottomSheetStates.Collapsed)
        }
    }

    BackHandler(outlineSheet.isVisible || optionsVisible || definitionVisible || canReturn) {
        when {
            outlineSheet.isVisible -> scope.launch { outlineSheet.hide() }
            optionsVisible -> scope.launch { optionsSheet.close() }
            definitionVisible -> vm.closeDefinition()
            else -> vm.returnToText()
        }
    }

    ModalBottomSheetLayout(
        sheetState = outlineSheet,
        sheetContent = {
            if (book != null) {
                BookOutline(book, visiblePosition) { entry ->
                    entry.locator?.let { vm.goTo(it, entry.target) }
                    scope.launch { outlineSheet.hide() }
                }
            } else Spacer(Modifier.height(1.dp))
        },
        sheetShape = MaterialTheme.shapes.large,
    ) {
        ModalSideSheet(
            sideSheetState = optionsSheet,
            gesturesEnabled = book != null && location != null,
            sideSheetContent = {
                if (book != null) {
                    BookReaderOptions(
                        vm = vm,
                        textStep = textStep,
                        isComplete = book.isComplete,
                        onTextStepChange = { textStep = it },
                        onToggleComplete = {
                            scope.launch { optionsSheet.close() }
                            scope.launch {
                                try {
                                    vm.setComplete(!book.isComplete)
                                } catch (error: CancellationException) {
                                    throw error
                                } catch (_: Exception) {
                                    snackbar.showSnackbar(getString(Res.string.error_default))
                                }
                            }
                        },
                    )
                }
            },
        ) {
            Scaffold(
                topBar = {
                    TopAppBar(
                        title = { Text(book?.metadata?.title.orEmpty(), maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) },
                        navigationIcon = {
                            IconButton(onClick = { if (canReturn) vm.returnToText() else onBack() }) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack,
                                    stringResource(if (canReturn) Res.string.book_back_to_text else Res.string.book_back))
                            }
                        },
                        actions = {
                            if (book != null && location != null) {
                                IconButton(onClick = { scope.launch { outlineSheet.show() } }) {
                                    Icon(Icons.AutoMirrored.Outlined.List, stringResource(Res.string.book_contents))
                                }
                                IconButton(onClick = { scope.launch { optionsSheet.open() } }) {
                                    Icon(Icons.Default.MoreVert, stringResource(Res.string.book_reader_options))
                                }
                            }
                        },
                    )
                },
                snackbarHost = { SnackbarHost(snackbar) },
            ) { padding ->
                Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                    val current = location
                    when {
                        result is Resource.Error -> ReaderLoadError(vm::reload)
                        current == null -> CircularProgressIndicator()
                        else -> ReaderPages(vm, current, textStep, { visiblePosition = it }) { link ->
                            scope.launch {
                                val opened = try {
                                    if (link.externalUrl != null) {
                                        openUrl(checkNotNull(link.externalUrl))
                                        true
                                    } else vm.follow(link)
                                } catch (error: CancellationException) {
                                    throw error
                                } catch (_: Exception) {
                                    false
                                }
                                if (!opened) snackbar.showSnackbar(getString(Res.string.book_link_unavailable))
                            }
                        }
                    }
                }
            }
            DefinitionBottomSheet(vm.definitions, definitionSheet, constraints.maxHeight)
        }
    }
}

@Composable
private fun BookReaderOptions(
    vm: BookReaderVM,
    textStep: Int,
    isComplete: Boolean,
    onTextStepChange: (Int) -> Unit,
    onToggleComplete: () -> Unit,
) {
    val selectionState by vm.selectionState.collectAsState()
    val dictPaths by vm.dictPaths.collectAsState()
    val optionModifier = Modifier.padding(horizontal = 8.dp).windowInsetsRightPadding()

    TextButton(onClick = { onTextStepChange(textStep + 1) }, enabled = textStep < 5, modifier = optionModifier) {
        Text(stringResource(Res.string.book_larger_text))
    }
    TextButton(onClick = { onTextStepChange(textStep - 1) }, enabled = textStep > -3, modifier = optionModifier) {
        Text(stringResource(Res.string.book_smaller_text))
    }
    TextButton(onClick = onToggleComplete, modifier = optionModifier) {
        Text(stringResource(if (isComplete) Res.string.book_mark_unfinished else Res.string.book_mark_finished))
    }
    Divider()

    TextHighlightingSettings(
        selectionState = selectionState,
        dictPaths = dictPaths,
        onCardSetWordSelectionChanged = vm::onCardSetWordSelectionChanged,
        onFilterDictSingleWordEntriesChanged = vm::onFilterDictSingleWordEntriesChanged,
        onDictSelectionChanged = vm::onDictSelectionChanged,
        onPhraseSelectionChanged = vm::onPhraseSelectionChanged,
        onPartOfSpeechSelectionChanged = vm::onPartOfSpeechSelectionChanged,
    )
}

@Composable
private fun ReaderPages(
    vm: BookReaderVM,
    location: BookReaderLocation,
    textStep: Int,
    onPosition: (BookLocator) -> Unit,
    onLink: (BookLink) -> Unit,
) = key(location.index) {
    val targetKey = BookChunkKey(location.target.sectionId, location.target.chunkIndex)
    val first = location.index.indexOf(targetKey) ?: 0
    val list = rememberLazyListState(initialFirstVisibleItemIndex = first)
    val chunks by vm.chunks.collectAsState()
    val annotations by vm.annotations.collectAsState()
    val error by vm.contentError.collectAsState()
    val geometry = remember { mutableStateMapOf<BookChunkKey, BookChunkGeometry>() }
    var restoredRevision by remember { mutableIntStateOf(-1) }
    var needsRestore by remember { mutableStateOf(true) }
    var lastVisible by remember { mutableStateOf<BookLocator?>(null) }

    val configuration = LocalConfiguration.current
    LaunchedEffect(location.revision, textStep, configuration.screenWidthDp, configuration.fontScale) {
        needsRestore = true
        val target = if (restoredRevision == location.revision) lastVisible ?: location.target else location.target
        val key = BookChunkKey(target.sectionId, target.chunkIndex)
        val index = location.index.indexOf(key) ?: first
        // Keep the destination loaded while Compose adjusts the positions of placeholder items.
        vm.onViewport(index, index)
        val neighborhood = (index - 1..index + 1).mapNotNull(location.index::keyAt)
        snapshotFlow { neighborhood.all { it in chunks } }.first { it }
        list.scrollToItem(index)
        if (target.utf16Offset > 0) {
            val offset = snapshotFlow { geometry[key]?.pixelAt(target.utf16Offset) }.filterNotNull().first()
            list.scrollToItem(index, offset)
        }
        restoredRevision = location.revision
        needsRestore = false
    }

    LaunchedEffect(list, location.index, location.revision) {
        snapshotFlow {
            if (needsRestore) return@snapshotFlow null
            val visible = list.layoutInfo.visibleItemsInfo
            (visible.firstOrNull()?.index ?: first) to (visible.lastOrNull()?.index ?: first)
        }.filterNotNull().collect { (start, end) -> vm.onViewport(start, end) }
    }

    LaunchedEffect(list, location.revision) {
        snapshotFlow {
            if (needsRestore) return@snapshotFlow null
            val key = location.index.keyAt(list.firstVisibleItemIndex) ?: return@snapshotFlow null
            val offset = geometry[key]?.offsetAt(list.firstVisibleItemScrollOffset) ?: return@snapshotFlow null
            key.locator(offset)
        }.filterNotNull().collect {
            lastVisible = it
            onPosition(it)
            vm.recordPosition(it, location.revision)
        }
    }

    SelectionContainer {
        LazyColumn(
            state = list,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 48.dp),
        ) {
            items(location.index.size, key = { index ->
                val key = checkNotNull(location.index.keyAt(index))
                "${key.sectionId}:${key.chunkIndex}"
            }) { index ->
                val key = checkNotNull(location.index.keyAt(index))
                val chunk = chunks[key]
                if (chunk == null) {
                    Box(Modifier.fillMaxWidth().height(220.dp), contentAlignment = Alignment.Center) {
                        if (error) ReaderLoadError(vm::retryContent) else CircularProgressIndicator()
                    }
                } else {
                    val measurement = remember(chunk.sectionId, chunk.index) { BookChunkGeometry() }
                    DisposableEffect(measurement) {
                        geometry[key] = measurement
                        onDispose { if (geometry[key] == measurement) geometry.remove(key) }
                    }
                    BookChunkContent(chunk, annotations[key] ?: BookChunkAnnotations(), 17 + 2 * textStep, measurement,
                        asset = vm::asset, onLink = onLink, onDefine = { vm.define(chunk, it, raw = false) })
                }
            }
        }
    }
}

@Composable
private fun ReaderLoadError(retry: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(stringResource(Res.string.book_unavailable))
        TextButton(onClick = retry) { Text(stringResource(Res.string.library_retry)) }
    }
}

private data class OutlineRow(val entry: BookNavigationEntry, val depth: Int, val hasChildren: Boolean)

@Composable
private fun BookOutline(book: Book, currentPosition: BookLocator?, onSelected: (BookNavigationEntry) -> Unit) {
    var kind by rememberSaveable { mutableStateOf(BookNavigationKind.TOC) }
    var collapsed by rememberSaveable { mutableStateOf(longArrayOf()) }
    val available = BookNavigationKind.entries.filter { option -> option == BookNavigationKind.TOC || book.navigation.any { it.kind == option } }
    val rows = remember(book.navigation, kind, collapsed) {
        val entries = book.navigation.filter { it.kind == kind }
        val grouped = entries.groupBy { it.parentId }
        buildList {
            fun traverse(parent: Long?, depth: Int) {
                for (entry in grouped[parent].orEmpty().sortedBy { it.siblingOrder }) {
                    val children = grouped.containsKey(entry.id)
                    add(OutlineRow(entry, depth, children))
                    if (children && entry.id !in collapsed) traverse(entry.id, depth + 1)
                }
            }
            traverse(null, 0)
        }
    }

    val activeEntry = remember(book.navigation, kind, currentPosition) {
        book.navigation.asSequence().filter { entry ->
            val locator = entry.locator ?: return@filter false
            currentPosition != null && entry.kind == kind && locator.sectionId == currentPosition.sectionId &&
                (locator.chunkIndex < currentPosition.chunkIndex ||
                    (locator.chunkIndex == currentPosition.chunkIndex && locator.utf16Offset <= currentPosition.utf16Offset))
        }.maxWithOrNull(compareBy<BookNavigationEntry> { it.locator?.chunkIndex }.thenBy { it.locator?.utf16Offset })?.id
    }
    val currentLabel = stringResource(Res.string.book_current_section)
    Column(Modifier.fillMaxWidth().fillMaxHeight(0.7f)) {
        if (available.size > 1) {
            TabRow(selectedTabIndex = available.indexOf(kind).coerceAtLeast(0)) {
                for (option in available) {
                    Tab(selected = kind == option, onClick = { kind = option }, text = { Text(outlineTitle(option)) })
                }
            }
        } else {
            Text(outlineTitle(kind), Modifier.padding(16.dp), style = MaterialTheme.typography.h6)
        }
        LazyColumn {
            if (rows.isEmpty()) {
                items(book.sections.filter { it.isLinear }, key = { "section:${it.id}" }) { section ->
                    val label = section.label ?: stringResource(Res.string.book_section_number, section.orderIndex + 1)
                    TextButton(onClick = {
                        onSelected(BookNavigationEntry(section.id, null, section.orderIndex, label, BookNavigationKind.TOC,
                            BookNavigationProvenance.HEADING, null, BookTarget(section.resourceKey), BookLocator(section.id, 0)))
                    }, Modifier.fillMaxWidth()) { Text(label) }
                }
            }
            items(rows, key = { "entry:${it.entry.id}" }) { row ->
                val entry = row.entry
                Row(
                    Modifier.fillMaxWidth().padding(start = (row.depth.coerceAtMost(6) * 14).dp, end = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (row.hasChildren) {
                        val isCollapsed = entry.id in collapsed
                        IconButton(onClick = {
                            collapsed = if (isCollapsed) collapsed.filterNot { it == entry.id }.toLongArray()
                            else collapsed + entry.id
                        }) {
                            Icon(if (isCollapsed) Icons.Outlined.ExpandMore else Icons.Outlined.ExpandLess,
                                stringResource(if (isCollapsed) Res.string.book_expand_entry else Res.string.book_collapse_entry))
                        }
                    } else Spacer(Modifier.width(48.dp))
                    val active = entry.id == activeEntry
                    TextButton(
                        onClick = { onSelected(entry) },
                        enabled = entry.locator != null,
                        modifier = Modifier.weight(1f).semantics { if (active) stateDescription = currentLabel },
                    ) {
                        Text(entry.label, Modifier.fillMaxWidth(),
                            style = if (active) MaterialTheme.typography.subtitle2 else MaterialTheme.typography.body1)
                    }
                }
            }
        }
    }
}

@Composable
private fun outlineTitle(kind: BookNavigationKind) = stringResource(when (kind) {
    BookNavigationKind.TOC -> Res.string.book_contents
    BookNavigationKind.LANDMARK -> Res.string.book_landmarks
    BookNavigationKind.PAGE_LABEL -> Res.string.book_page_labels
})
