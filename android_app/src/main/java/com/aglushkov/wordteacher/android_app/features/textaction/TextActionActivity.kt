package com.aglushkov.wordteacher.android_app.features.textaction

import android.content.ContentResolver
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.util.Patterns
import androidx.activity.compose.setContent
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.material.*
import androidx.compose.material.AppBarDefaults.TopAppBarElevation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.aglushkov.wordteacher.android_app.EXTRA_ARTICLE_ID
import com.aglushkov.wordteacher.android_app.EXTRA_BOOK_ID
import com.aglushkov.wordteacher.android_app.features.book.SharedBookImportUI
import com.aglushkov.wordteacher.android_app.features.book.bookImportViewModel
import com.aglushkov.wordteacher.shared.repository.book.BookUrlImportResult
import com.aglushkov.wordteacher.android_app.MainActivity
import com.aglushkov.wordteacher.android_app.compose.ComposeAppTheme
import com.aglushkov.wordteacher.android_app.features.textaction.di.DaggerTextActionComponent
import com.aglushkov.wordteacher.android_app.features.textaction.di.TextActionComponent
import com.aglushkov.wordteacher.android_app.di.AppComponentOwner
import com.aglushkov.wordteacher.shared.features.definitions.vm.DefinitionsRouter
import com.aglushkov.wordteacher.shared.features.textaction.TextActionDecomposeComponent
import com.arkivanov.decompose.defaultComponentContext
import java.net.URL
import kotlinx.coroutines.launch
import wordteacher.shared.generated.resources.Res
import com.aglushkov.wordteacher.shared.features.add_article.views.AddArticleUI
import com.aglushkov.wordteacher.shared.features.add_article.vm.AddArticleRouter
import com.aglushkov.wordteacher.shared.features.definitions.views.DefinitionsUI
import com.aglushkov.wordteacher.shared.features.textaction.TextActionDecomposeComponentRouter
import com.aglushkov.wordteacher.shared.general.BindSnackbarEventHolder
import com.aglushkov.wordteacher.shared.general.SnackbarUI
import com.aglushkov.wordteacher.shared.general.resource.StringResourceWrapper
import com.aglushkov.wordteacher.shared.general.views.windowInsetsVerticalPaddingWithIME
import com.arkivanov.decompose.extensions.compose.stack.Children
import com.arkivanov.decompose.extensions.compose.stack.animation.slide
import com.arkivanov.decompose.extensions.compose.stack.animation.stackAnimation
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import wordteacher.shared.generated.resources.create_note
import wordteacher.shared.generated.resources.field_search_24
import wordteacher.shared.generated.resources.tab_add_article
import wordteacher.shared.generated.resources.tab_definitions

class TextActionActivity: AppCompatActivity() {
    private lateinit var textActionDecomposeComponent: TextActionDecomposeComponent
    private val bookImport by bookImportViewModel { (applicationContext as AppComponentOwner).appComponent.bookImportRepository() }
    private val bottomBarTabs = listOf(
        ScreenTab.Definitions,
        ScreenTab.AddArticle,
//        ScreenTab.Notes // TODO: remove completely or repair
    )

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        bookImport.newShare()
        setIntent(intent)
        recreate()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        var intentString = intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT) // from action.PROCESS_TEXT
            ?: intent.getCharSequenceExtra(Intent.EXTRA_TEXT) // from action.ACTION_SEND
        ?: intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)?.toString() ?: ""
//        val newLineIndex = intentString.indexOf('\n')
//        if (newLineIndex != -1) {
//            intentString = intentString.substring(0, newLineIndex)
//        }
        if (intentString.isNotEmpty() && intentString.first() == '"' && intentString.last() == '"'){
            intentString = intentString.substring(1, intentString.length-1)
        }

        var text: CharSequence? = null
        var urlString: String? = null

        // TODO: move this login into VM layer
        // try parse using WEB_URL
        val matcher = Patterns.WEB_URL.matcher(intentString)
        while (urlString == null && matcher.find()) {
            val candidate = intentString.subSequence(matcher.start(), matcher.end()).toString()
            urlString = runCatching { URL(candidate).toString() }.getOrNull()
        }

        // try parse the whole string
        if (urlString == null) {
            try {
                val scheme = Uri.parse(intentString.toString()).scheme
                if (
                    listOf(
                        ContentResolver.SCHEME_CONTENT,
                        ContentResolver.SCHEME_FILE,
                        ContentResolver.SCHEME_ANDROID_RESOURCE
                    ).contains(scheme)
                ) {
                    urlString = intentString.toString()
                }
            } catch (e: Throwable) {
            }
        }

        if (urlString == null) {
            text = intentString
        }

        val context = defaultComponentContext()
        val deps = (applicationContext as AppComponentOwner).appComponent

        textActionDecomposeComponent = DaggerTextActionComponent.builder()
            .setAppComponent(deps)
            .setComponentContext(context)
            .setConfig(TextActionComponent.Config(text?.toString() ?: "", urlString))
            .build()
            .textActionDecomposeComponent()
        textActionDecomposeComponent.router = object : TextActionDecomposeComponentRouter {
            override fun openArticle(id: Long) {
                this@TextActionActivity.openArticle(id)
            }
        }

        val sharedBookUrl = urlString?.takeIf {
            intent.action == Intent.ACTION_SEND &&
                (it.startsWith("https://", ignoreCase = true) || it.startsWith("http://", ignoreCase = true))
        }
        if (sharedBookUrl != null) {
            bookImport.checkSharedUrl(sharedBookUrl)
        } else if (urlString != null || text?.length?.let { it >= 100 } == true) {
            val resultUrl = urlString ?: text?.toString().orEmpty()
            textActionDecomposeComponent.setMode(TextActionDecomposeComponent.Mode.OnlyArticleTab(resultUrl))
        } else {
            textActionDecomposeComponent.setMode(TextActionDecomposeComponent.Mode.OnlyDefinitionTab)
        }

        setContent {
            BindSnackbarEventHolder(textActionDecomposeComponent) {
                ComposeUI(sharedBookUrl)
            }
        }
    }

    @Composable
    private fun ComposeUI(sharedBookUrl: String?) {
        val showArticle by bookImport.showArticle.collectAsState()
        val importState by bookImport.state.collectAsState()
        LaunchedEffect(sharedBookUrl, showArticle) {
            if (showArticle && sharedBookUrl != null) {
                textActionDecomposeComponent.setMode(TextActionDecomposeComponent.Mode.OnlyArticleTab(sharedBookUrl))
            }
        }
        if (sharedBookUrl != null && !showArticle) {
            LaunchedEffect(importState) {
                when (val result = importState.data()) {
                    is BookUrlImportResult.Imported -> {
                        bookImport.clear()
                        openBook(result.bookId)
                    }
                    is BookUrlImportResult.WebPage -> if (result.downloads.isEmpty()) bookImport.addArticle()
                    null -> Unit
                }
            }
        }
        ComposeAppTheme {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsVerticalPaddingWithIME(),
            ) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colors.background
                ) {
                    if (sharedBookUrl != null && !showArticle) {
                        SharedBookImportUI(importState, bookImport::addArticle, bookImport::retry,
                            bookImport::retryWithEncoding, bookImport::download) {
                            bookImport.clear()
                            finish()
                        }
                    } else {
                        MainUI()
                    }
                }

                SnackbarUI()
            }
        }
    }

    @Composable
    private fun MainUI() {
        val coroutineScope = rememberCoroutineScope()

        Box(
            modifier = Modifier.fillMaxSize()
        ) {
            Scaffold(
                bottomBar = {
                    if (textActionDecomposeComponent.needShowTabs()) {
                        BottomNavigationBarUI(textActionDecomposeComponent)
                    }
                }
            ) { innerPadding ->
                Children(
                    stack = textActionDecomposeComponent.childStack,
                    animation = stackAnimation(slide())
                ) {
                    when (val instance = it.instance) {
                        is TextActionDecomposeComponent.Child.Definitions -> DefinitionsUI(
                            vm = instance.vm.apply {
                                router = object : DefinitionsRouter {
                                    override fun openCardSets() {
                                        textActionDecomposeComponent.openCardSets()
                                    }

                                    override fun onLocalCardSetUpdated(cardSetId: Long) {
                                        textActionDecomposeComponent.onCardSetUpdated(cardSetId)
                                    }

                                    override fun onDefinitionsClosed() {
                                        // won't happen
                                    }

                                    override fun openDictConfigs() {
                                        // won't happen
                                    }
                                }
                            },
                            modalModifier = Modifier.padding(innerPadding)
                        )
                        is TextActionDecomposeComponent.Child.AddArticle -> {
                            AddArticleUI(
                                vm = instance.vm.apply {
                                    router = object : AddArticleRouter {
                                        override fun onArticleCreated(createdArticleId: Long?) {
                                            coroutineScope.launch {
                                                if (createdArticleId != null) {
                                                    textActionDecomposeComponent.onArticleCreated(createdArticleId)
                                                }
                                            }
                                        }

                                        override fun onError(text: StringResourceWrapper) {
                                            textActionDecomposeComponent.onError(text)
                                        }
                                    }
                                },
                                modifier = Modifier.padding(innerPadding),
                            )
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun BottomNavigationBarUI(component: TextActionDecomposeComponent) {
        val childStack = component.childStack.subscribeAsState()
        val activeChild by remember(childStack) {
            derivedStateOf {
                childStack.value.active
            }
        }
        BottomNavigation(
            modifier = Modifier.requiredHeight(56.dp),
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
                            is ScreenTab.Definitions -> component.openDefinitions()
                            is ScreenTab.AddArticle -> component.openAddArticle()
//                            is ScreenTab.Notes -> component.openAddNote()
                        }
                    },
                    icon = {
                        Icon(
                            painter = painterResource(tab.icon),
                            contentDescription = null,
                            tint = color
                        )
                    },
                    label = {
                        Text(
                            stringResource(tab.name),
                            color = color
                        )
                    }
                )
            }
        }
    }

    private fun openBook(id: Long) {
        startActivity(Intent(this, MainActivity::class.java).putExtra(EXTRA_BOOK_ID, id))
        finish()
    }

    private fun openArticle(id: Long) {
        this@TextActionActivity.startActivity(
            Intent(
                this@TextActionActivity,
                MainActivity::class.java
            ).apply {
                putExtra(EXTRA_ARTICLE_ID, id)
            }
        )
        this@TextActionActivity.finish()
    }

    sealed class ScreenTab(val name: StringResource, val icon: DrawableResource, val decomposeChildConfigClass: Class<*>) {
        object Definitions : ScreenTab(Res.string.tab_definitions, Res.drawable.field_search_24, TextActionDecomposeComponent.ChildConfiguration.DefinitionConfiguration::class.java)
        object AddArticle : ScreenTab(Res.string.tab_add_article, Res.drawable.create_note, TextActionDecomposeComponent.ChildConfiguration.AddArticleConfiguration::class.java)
//        object Notes : ScreenTab(Res.string.tab_notes.resourceId, R.drawable.ic_tab_notes, TextActionDecomposeComponent.ChildConfiguration.AddNoteConfiguration::class.java)
    }
}
