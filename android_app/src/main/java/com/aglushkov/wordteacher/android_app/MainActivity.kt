package com.aglushkov.wordteacher.android_app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.compose.ReportDrawnWhen
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.material.AppBarDefaults.TopAppBarElevation
import androidx.compose.material.BottomNavigation
import androidx.compose.material.BottomNavigationItem
import androidx.compose.material.Icon
import androidx.compose.material.LocalContentColor
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Scaffold
import androidx.compose.material.Surface
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.aglushkov.wordteacher.android_app.features.book.BookImage
import com.aglushkov.wordteacher.android_app.features.book.BookImportDialog
import com.aglushkov.wordteacher.android_app.features.book.BookReaderUI
import com.aglushkov.wordteacher.android_app.features.book.bookImportViewModel
import com.aglushkov.wordteacher.shared.repository.book.BookUrlImportResult
import wordteacher.shared.generated.resources.library_title
import com.aglushkov.wordteacher.android_app.compose.ComposeAppTheme
import com.aglushkov.wordteacher.android_app.di.AppComponent
import com.aglushkov.wordteacher.android_app.di.AppComponentOwner
import com.aglushkov.wordteacher.android_app.features.learning.views.LearningUI
import com.aglushkov.wordteacher.android_app.features.learning.views.LearningUIDialog
import com.aglushkov.wordteacher.android_app.features.learning_session_result.views.LearningSessionResultUI
import com.aglushkov.wordteacher.android_app.features.learning_session_result.views.LearningSessionResultUIDialog
import com.aglushkov.wordteacher.android_app.helper.EmailOpenerImpl
import com.aglushkov.wordteacher.android_app.helper.FileOpenControllerImpl
import com.aglushkov.wordteacher.shared.features.MainDecomposeComponent
import com.aglushkov.wordteacher.shared.features.TabDecomposeComponent
import com.aglushkov.wordteacher.shared.features.add_article.views.AddArticleUIDialog
import com.aglushkov.wordteacher.shared.features.add_article.vm.AddArticleRouter
import com.aglushkov.wordteacher.shared.features.article.views.ArticleUI
import com.aglushkov.wordteacher.shared.features.article.vm.ArticleVM
import com.aglushkov.wordteacher.shared.features.articles.views.ArticlesUI
import com.aglushkov.wordteacher.shared.features.cardset.views.CardSetUI
import com.aglushkov.wordteacher.shared.features.cardset.vm.CardSetRouter
import com.aglushkov.wordteacher.shared.features.cardset_info.views.CardSetInfoUI
import com.aglushkov.wordteacher.shared.features.cardset_info.vm.CardSetInfoRouter
import com.aglushkov.wordteacher.shared.features.cardset_info.vm.CardSetInfoVM
import com.aglushkov.wordteacher.shared.features.cardset_json_import.views.CardSetJsonImportUIDialog
import com.aglushkov.wordteacher.shared.features.cardsets.views.CardSetsUI
import com.aglushkov.wordteacher.shared.features.dashboard.DashboardUI
import com.aglushkov.wordteacher.shared.features.definitions.views.DefinitionsUI
import com.aglushkov.wordteacher.shared.features.definitions.views.DefinitionsUIDialog
import com.aglushkov.wordteacher.shared.features.definitions.vm.DefinitionsRouter
import com.aglushkov.wordteacher.shared.features.definitions.vm.DefinitionsVM
import com.aglushkov.wordteacher.shared.features.dict_configs.views.DictConfigsUI
import com.aglushkov.wordteacher.shared.features.find_article.FindArticleUIDialog
import com.aglushkov.wordteacher.shared.features.find_article.FindArticleVM
import com.aglushkov.wordteacher.shared.features.learning.vm.LearningRouter
import com.aglushkov.wordteacher.shared.features.learning.vm.LearningVM
import com.aglushkov.wordteacher.shared.features.learning.vm.SessionCardResult
import com.aglushkov.wordteacher.shared.features.learning_session_result.vm.LearningSessionResultRouter
import com.aglushkov.wordteacher.shared.features.settings.views.SettingsUI
import com.aglushkov.wordteacher.shared.general.BindSnackbarEventHolder
import com.aglushkov.wordteacher.shared.general.SimpleRouter
import com.aglushkov.wordteacher.shared.general.SnackbarUI
import com.aglushkov.wordteacher.shared.general.resource.StringResourceWrapper
import com.aglushkov.wordteacher.shared.general.resource.isLoaded
import com.aglushkov.wordteacher.shared.general.views.slideFromRight
import com.aglushkov.wordteacher.shared.general.views.windowInsetsVerticalPadding
import wordteacher.shared.generated.resources.Res
import com.arkivanov.decompose.defaultComponentContext
import com.arkivanov.decompose.extensions.compose.stack.Children
import com.arkivanov.decompose.extensions.compose.stack.animation.predictiveback.predictiveBackAnimation
import com.arkivanov.decompose.extensions.compose.stack.animation.slide
import com.arkivanov.decompose.extensions.compose.stack.animation.stackAnimation
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import wordteacher.shared.generated.resources.dashboard_title
import wordteacher.shared.generated.resources.ic_field_search_24
import wordteacher.shared.generated.resources.ic_learning
import wordteacher.shared.generated.resources.ic_tab_article_24
import wordteacher.shared.generated.resources.ic_tab_settings_24
import wordteacher.shared.generated.resources.tab_dashboard_24
import wordteacher.shared.generated.resources.tab_definitions
import wordteacher.shared.generated.resources.tab_learning
import wordteacher.shared.generated.resources.tab_settings

class MainActivity : AppCompatActivity(), Router {
    private val bottomBarTabs = listOf(
        ScreenTab.Dashboard,
        ScreenTab.Articles,
        ScreenTab.CardSets,
        ScreenTab.Definitions,
        ScreenTab.Settings
    )

    private lateinit var mainDecomposeComponent: MainDecomposeComponent
    private val bookImport by bookImportViewModel { appComponent().bookImportRepository() }
    private val bookPicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) bookImport.pick(uri)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        this.intent = intent
        handleIntent()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        (appComponent().wordFrequencyFileOpenController() as FileOpenControllerImpl).bind(this)
        (appComponent().dslDictOpenController() as FileOpenControllerImpl).bind(this)
        appComponent().googleAuthRepository().bind(this)
        appComponent().vkAuthController().bind(this)
        appComponent().telegramAuthController().bind(this)
        appComponent().yandexAuthController().bind(this)
        appComponent().webLinkOpenerImpl().bind(this)
        (appComponent().emailOpener() as EmailOpenerImpl).bind(this)
        appComponent().notificationPermissionRepository().bind(this)
        setupComposeLayout()
        handleIntent()

        appComponent().fillMisspellingDBControllerImpl().loadIfNotLoaded()
    }

    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted: Boolean ->
        //
    }
    fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED) {
            } else {
                requestPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        } else {
            //
        }
    }

    private fun handleIntent() {
        val bookId = intent?.getLongExtra(EXTRA_BOOK_ID, 0L) ?: 0L
        val articleId = intent?.getLongExtra(EXTRA_ARTICLE_ID, 0L) ?: 0L
        intent?.removeExtra(EXTRA_BOOK_ID)
        intent?.removeExtra(EXTRA_ARTICLE_ID)
        when {
            bookId != 0L -> openImportedBook(bookId)
            articleId != 0L -> {
                mainDecomposeComponent.popToRoot()
                (mainDecomposeComponent.childStack.value.active.instance as? MainDecomposeComponent.Child.Tabs)
                    ?.vm?.openArticles()
                mainDecomposeComponent.openArticle(ArticleVM.State(articleId))
            }
        }
    }

    private fun openImportedBook(bookId: Long) {
        mainDecomposeComponent.popToRoot()
        (mainDecomposeComponent.childStack.value.active.instance as? MainDecomposeComponent.Child.Tabs)
            ?.vm?.openArticles()
        mainDecomposeComponent.openBook(bookId)
    }

    private fun setupComposeLayout() {
        val context = defaultComponentContext()
        val deps = appComponent()
//        deps.routerResolver().setRouter(this)

        mainDecomposeComponent = DaggerMainComposeComponent.builder()
            .setComponentContext(context)
            .setAppComponent(deps)
            .build()
            .mainDecomposeComponent()

        enableEdgeToEdge()
        setContent {
            BindSnackbarEventHolder(mainDecomposeComponent) {
                ComposeUI()
            }
        }
    }

    private fun appComponent(): AppComponent =
        (applicationContext as AppComponentOwner).appComponent

    private fun clipboardRepository() = appComponent().clipboardRepository()

    @Composable
    private fun ComposeUI() {
        val importState by bookImport.state.collectAsState()
        LaunchedEffect(importState) {
            val imported = importState.data() as? BookUrlImportResult.Imported ?: return@LaunchedEffect
            openImportedBook(imported.bookId)
            bookImport.clear()
        }
        ComposeAppTheme(isDebug = appComponent().isDebug()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsVerticalPadding(),
            ) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colors.background
                ) {
                    mainUI()
                    dialogUI()
                    BookImportDialog(importState, bookImport::clear, bookImport::retry, bookImport::retryWithEncoding)
                }

                SnackbarUI()
            }
        }
    }

    @Composable
    private fun mainUI() {
        Box(
            modifier = Modifier.fillMaxSize()
        ) {
            Children(
                stack = mainDecomposeComponent.childStack,
                modifier = Modifier,
                animation = predictiveBackAnimation(
                    backHandler = mainDecomposeComponent.backHandler,
                    fallbackAnimation = stackAnimation(slideFromRight()),
                    onBack = mainDecomposeComponent::back
                )
            ) {
                when (val instance = it.instance) {
                    is MainDecomposeComponent.Child.Tabs -> TabsUI(component = instance.vm)
                    is MainDecomposeComponent.Child.BookReader -> {
                        val reader = instance.vm
                        reader.definitions.router = object : DefinitionsRouter {
                            override fun openCardSets() = mainDecomposeComponent.openCardSets()
                            override fun onLocalCardSetUpdated(cardSetId: Long) = mainDecomposeComponent.onCardSetUpdated(cardSetId)
                            override fun onDefinitionsClosed() = reader.closeDefinition()
                            override fun openDictConfigs() = mainDecomposeComponent.openDictConfigs()
                        }
                        BookReaderUI(reader, mainDecomposeComponent::back, appComponent().webLinkOpenerImpl()::open)
                    }
                    is MainDecomposeComponent.Child.Article -> ArticleUI(
                        mediaLoader = appComponent().articleMediaLoader(),
                        vm = instance.vm.apply {
                            router = mainDecomposeComponent
                            definitionsVM.router = object : DefinitionsRouter {
                                override fun openCardSets() {
                                    mainDecomposeComponent.openCardSets()
                                }

                                override fun onLocalCardSetUpdated(cardSetId: Long) {
                                    mainDecomposeComponent.onCardSetUpdated(cardSetId)
                                }

                                override fun onDefinitionsClosed() {
                                    // won't happen
                                }

                                override fun openDictConfigs() {
                                    mainDecomposeComponent.openDictConfigs()
                                }
                            }
                        }
                    )
                    is MainDecomposeComponent.Child.CardSet -> CardSetUI(
                        vm = instance.vm.apply {
                            router = object : CardSetRouter {
                                override fun openLearning(state: LearningVM.State) {
                                    mainDecomposeComponent.openLearning(state)
                                }
                                override fun closeCardSet() {
                                    mainDecomposeComponent.back()
                                }
                                override fun openCardSetInfo(state: CardSetInfoVM.State) {
                                    mainDecomposeComponent.openCardSetInfo(state)
                                }
                            }
                        }
                    )
                    is MainDecomposeComponent.Child.CardSetInfo -> CardSetInfoUI(
                        vm = instance.vm.apply {
                            router = object : CardSetInfoRouter {
                                override fun openAddArticle(url: String, showNeedToCreateCardSet: Boolean) {
                                    mainDecomposeComponent.openAddArticle(url, showNeedToCreateCardSet)
                                }

                                override fun onClosed() {
                                    mainDecomposeComponent.back()
                                }
                            }
                        }
                    )
                    is MainDecomposeComponent.Child.CardSets -> CardSetsUI(
                        vm = instance.vm.apply {
                            router = mainDecomposeComponent
                        }, onBackHandler = {
                            mainDecomposeComponent.back()
                        }
                    )
                    is MainDecomposeComponent.Child.Learning -> LearningUI(vm = instance.vm)
                    is MainDecomposeComponent.Child.LearningSessionResult -> LearningSessionResultUI(vm = instance.vm)
                    is MainDecomposeComponent.Child.DictConfigs -> DictConfigsUI(
                        vm = instance.vm.apply {
                            router = mainDecomposeComponent
                        },
                        onBackPressed = {
                            mainDecomposeComponent.back()
                        }
                    )
                    else -> throw RuntimeException("mainUI: Not implemented ${instance}")
                }
            }
        }
    }

    @OptIn(ExperimentalFoundationApi::class)
    @Composable
    private fun TabsUI(component: TabDecomposeComponent) {
        Scaffold(
            bottomBar = {
                BottomNavigationBarUI(component)
            }
        ) { innerPadding ->
            Children(
                stack = component.childStack,
                animation = predictiveBackAnimation(
                    component.backHandler,
                    stackAnimation(slide()),
                    onBack = component::back
                )
            ) {
                when (val instance = it.instance) {
                    is TabDecomposeComponent.Child.Dashboard -> {
                        DashboardUI(
                            vm = instance.vm.apply {
                                router = mainDecomposeComponent
                            },
                            modifier = Modifier.padding(innerPadding),
                            fullyDrawnBlock = if (fullyDrawnReporter.isFullyDrawnReported) {
                                null
                            } else {
                                {
                                    val isDataLoaded by instance.vm.isDataLoaded.collectAsState()
                                    ReportDrawnWhen { isDataLoaded }
                                }
                            },
                            //contentModifier = Modifier.withWindowInsetsHorizontalPadding()
                        )
                    }
                    is TabDecomposeComponent.Child.Definitions -> DefinitionsUI(
                        vm = instance.vm.apply {
                            router = object : DefinitionsRouter {
                                override fun openCardSets() {
                                    mainDecomposeComponent.openCardSets()
                                }

                                override fun onLocalCardSetUpdated(cardSetId: Long) {
                                    mainDecomposeComponent.onCardSetUpdated(cardSetId)
                                }

                                override fun onDefinitionsClosed() {
                                    // won't happen
                                }

                                override fun openDictConfigs() {
                                    mainDecomposeComponent.openDictConfigs()
                                }
                            }
                        },
                        modalModifier = Modifier.padding(innerPadding)
                    )
                    is TabDecomposeComponent.Child.CardSets -> CardSetsUI(
                        vm = instance.vm.apply {
                            router = mainDecomposeComponent
                        },
                        modifier = Modifier.padding(innerPadding)
                    )
                    is TabDecomposeComponent.Child.Articles -> ArticlesUI(
                        vm = instance.vm.apply {
                            router = mainDecomposeComponent
                        },
                        modifier = Modifier.padding(innerPadding),
                        onImportBook = {
                            bookPicker.launch(arrayOf(
                                "application/epub+zip", "application/x-fictionbook+xml", "application/fb2+xml",
                                "text/plain", "text/markdown", "text/x-markdown",
                                "text/html", "application/xhtml+xml",
                                "application/octet-stream", "application/zip", "*/*",
                            ))
                        },
                        bookCover = { book ->
                            BookImage(book.coverAssetId, null, { id -> appComponent().bookRepository().asset(book.id, id) },
                                modifier = Modifier.fillMaxSize(), bookId = book.id)
                        },
                    )
                    is TabDecomposeComponent.Child.Settings -> SettingsUI(
                        vm = instance.vm.apply {
                            router = mainDecomposeComponent
                        },
                        modifier = Modifier.padding(innerPadding)
                    )
                }
            }

            Box(modifier = Modifier.padding(innerPadding).fillMaxSize()) {
                SnackbarUI()
            }
        }
    }

    @Composable
    private fun dialogUI() {
        val dialogs = mainDecomposeComponent.dialogsStateFlow.subscribeAsState()
        val children = dialogs.value.backStack + dialogs.value.active

        children.onEach { child ->
            when (val instance = child.instance) {
                is MainDecomposeComponent.Child.AddArticle ->
                    AddArticleUIDialog(
                        vm = instance.vm.apply {
                            router = object : AddArticleRouter {
                                override fun onArticleCreated(createdArticleId: Long?) {
                                    mainDecomposeComponent.popDialog(child.configuration) {
                                        if (createdArticleId != null) {
                                            mainDecomposeComponent.onArticleCreated(createdArticleId)
                                        }
                                    }
                                }

                                override fun onError(text: StringResourceWrapper) {
                                    mainDecomposeComponent.onError(text)
                                }
                            }
                        },
                    )
                is MainDecomposeComponent.Child.FindArticle ->
                    FindArticleUIDialog(
                        vm = instance.vm.apply {
                            router = object : FindArticleVM.Router {
                                override fun openAddArticle(
                                    url: String?,
                                    showNeedToCreateCardSet: Boolean
                                ) {
                                    mainDecomposeComponent.openAddArticle(url, showNeedToCreateCardSet)
                                }

                                override fun onClosed() {
                                    mainDecomposeComponent.popDialog(child.configuration)
                                }
                            }
                        }
                    )
                is MainDecomposeComponent.Child.Learning ->
                    LearningUIDialog(
                        vm = instance.vm.apply {
                            router = object : LearningRouter {
                                override fun openLearningSessionResult(results: List<SessionCardResult>) {
                                    mainDecomposeComponent.openLearningSessionResult(results)
                                }

                                override fun openDefinitions(state: DefinitionsVM.State) {
                                    mainDecomposeComponent.openDefinitions(state)
                                }

                                override fun onScreenFinished(
                                    inner: Any,
                                    result: SimpleRouter.Result
                                ) {
                                    mainDecomposeComponent.popDialog(child.configuration)
                                }
                            }
                        }
                    )
                is MainDecomposeComponent.Child.LearningSessionResult -> {
                    LearningSessionResultUIDialog(
                        vm = instance.vm.apply {
                            router = object : LearningSessionResultRouter {
                                override fun onScreenFinished(inner: Any, result: SimpleRouter.Result) {
                                    mainDecomposeComponent.popDialog(child.configuration)
                                }

                                override fun openDefinitions(state: DefinitionsVM.State) {
                                    mainDecomposeComponent.openDefinitions(state)
                                }
                            }
                        }
                    )
                }
                is MainDecomposeComponent.Child.CardSetJsonImport ->
                    CardSetJsonImportUIDialog(
                        vm = instance.vm,
                        onCardSetCreated = {
                            mainDecomposeComponent.popDialog(child.configuration)
                        }
                    )
                is MainDecomposeComponent.Child.Definitions ->
                    DefinitionsUIDialog(
                        vm = instance.vm.apply {
                            router = object : DefinitionsRouter {
                                override fun openCardSets() {
                                    mainDecomposeComponent.openCardSets()
                                }

                                override fun onLocalCardSetUpdated(cardSetId: Long) {
                                    mainDecomposeComponent.onCardSetUpdated(cardSetId)
                                }

                                override fun onDefinitionsClosed() {
                                    mainDecomposeComponent.popDialog(child.configuration)
                                }

                                override fun openDictConfigs() {
                                    mainDecomposeComponent.openDictConfigs()
                                }
                            }
                        },
                    )
                else -> {}
            }
        }
    }

    @Composable
    private fun BottomNavigationBarUI(component: TabDecomposeComponent) {
        val childStack = component.childStack.subscribeAsState()
        val activeChild by remember(childStack) {
            derivedStateOf {
                childStack.value.active
            }
        }
        BottomNavigation(
            modifier = Modifier.requiredHeight(56.dp)
                .semantics{
                    testTagsAsResourceId = true
                },
            elevation = TopAppBarElevation
        ) {
            bottomBarTabs.forEachIndexed { index, tab ->
                val isSelected = tab.decomposeChildConfigClass == activeChild.configuration::class.java
                val color = if (isSelected) {
                    if (MaterialTheme.colors.isLight) {
                        LocalContentColor.current
                    } else {
                        MaterialTheme.colors.secondary
                    }
                } else {
                    LocalContentColor.current.copy(alpha = 0.8f)
                }
                BottomNavigationItem(
                    selected = isSelected,
                    onClick = {
                        when (tab) {
                            is ScreenTab.Dashboard -> component.openDashboard()
                            is ScreenTab.Definitions -> component.openDefinitions()
                            is ScreenTab.CardSets -> component.openCardSets()
                            is ScreenTab.Articles -> component.openArticles()
                            is ScreenTab.Settings -> component.openSettings()
                        }
                    },
                    icon = {
                        Icon(
                            painter = painterResource(tab.iconRes),
                            contentDescription = null,
                            tint = color
                        )
                    },
                    label = {
                        Text(
                            stringResource(tab.name),
                            color = color
                        )
                    },
                    modifier = Modifier
                        .testTag("tab_$index")
                )
            }
        }
    }

    // Router

//    override fun openAddArticle() {
//        mainDecomposeComponent.openAddArticle()
//    }

    override fun openBook(bookId: Long) = mainDecomposeComponent.openBook(bookId)

    override fun onReadingListError(text: StringResourceWrapper) = mainDecomposeComponent.onReadingListError(text)

    override fun openFindArticle() {
        mainDecomposeComponent.openFindArticle()
    }

    override fun openArticle(state: ArticleVM.State) {
        mainDecomposeComponent.openArticle(state)
    }

    override fun closeArticle() {
        mainDecomposeComponent.back()
    }
}

sealed class ScreenTab(val name: StringResource, val iconRes: DrawableResource, val decomposeChildConfigClass: Class<*>) {
    data object Dashboard : ScreenTab(Res.string.dashboard_title, Res.drawable.tab_dashboard_24, TabDecomposeComponent.ChildConfiguration.DashboardConfiguration::class.java)
    data object Definitions : ScreenTab(Res.string.tab_definitions, Res.drawable.ic_field_search_24, TabDecomposeComponent.ChildConfiguration.DefinitionConfiguration::class.java)
    data object CardSets : ScreenTab(Res.string.tab_learning, Res.drawable.ic_learning, TabDecomposeComponent.ChildConfiguration.CardSetsConfiguration::class.java)
    data object Articles : ScreenTab(Res.string.library_title, Res.drawable.ic_tab_article_24, TabDecomposeComponent.ChildConfiguration.ArticlesConfiguration::class.java)
    data object Settings : ScreenTab(Res.string.tab_settings, Res.drawable.ic_tab_settings_24, TabDecomposeComponent.ChildConfiguration.SettingsConfiguration::class.java)
}

const val EXTRA_ARTICLE_ID = "articleId"
const val EXTRA_BOOK_ID = "bookId"
