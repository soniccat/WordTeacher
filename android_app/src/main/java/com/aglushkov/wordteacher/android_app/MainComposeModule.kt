package com.aglushkov.wordteacher.android_app

import com.aglushkov.wordteacher.android_app.di.AppComponent
import com.aglushkov.wordteacher.android_app.features.learning.di.DaggerLearningComponent
import com.aglushkov.wordteacher.android_app.features.learning_session_result.di.DaggerLearningSessionResultComponent
import com.aglushkov.wordteacher.shared.features.MainDecomposeComponent
import com.aglushkov.wordteacher.shared.features.MainDecomposeComponentImpl
import com.aglushkov.wordteacher.shared.features.add_article.di.DaggerAddArticleComposeComponent
import com.aglushkov.wordteacher.shared.features.add_article.vm.AddArticleVM
import com.aglushkov.wordteacher.shared.features.article.di.DaggerArticleComposeComponent
import com.aglushkov.wordteacher.shared.features.book.BookReaderDecomposeComponent
import com.aglushkov.wordteacher.shared.features.cardset.di.DaggerCardSetComponent
import com.aglushkov.wordteacher.shared.features.cardset.vm.CardSetVM
import com.aglushkov.wordteacher.shared.features.cardsets.di.DaggerCardSetsComponent
import com.aglushkov.wordteacher.shared.features.cardsets.vm.CardSetsVM
import com.aglushkov.wordteacher.shared.features.dict_configs.di.DaggerDictConfigsComponent
import com.aglushkov.wordteacher.shared.features.cardset_json_import.di.DaggerCardSetJsonImportComponent
import com.aglushkov.wordteacher.shared.features.cardset_info.di.DaggerCardSetInfoComponent
import com.aglushkov.wordteacher.shared.features.definitions.di.DaggerDefinitionsComposeComponent
import com.aglushkov.wordteacher.shared.features.cardset_info.vm.CardSetInfoVM
import com.aglushkov.wordteacher.shared.features.definitions.vm.DefinitionsVM
import com.aglushkov.wordteacher.shared.features.find_article.DaggerFindArticleComponent
import com.aglushkov.wordteacher.shared.features.learning.vm.LearningVM
import com.aglushkov.wordteacher.shared.features.learning_session_result.vm.LearningSessionResultVM
import com.aglushkov.wordteacher.shared.repository.cardset.CardsRepository
import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.childContext
import dagger.Module
import dagger.Provides

@Module
class MainComposeModule {
    @Provides
    fun mainDecomposeComponentFactory(
        appComponent: AppComponent
    ): (context: ComponentContext, configuration: MainDecomposeComponent.ChildConfiguration) -> Any =
        { context: ComponentContext, configuration: MainDecomposeComponent.ChildConfiguration ->
            when (configuration) {
                is MainDecomposeComponent.ChildConfiguration.BookConfiguration -> {
                    val definitions = DaggerDefinitionsComposeComponent.builder()
                        .setComponentContext(context.childContext("bookDefinitions"))
                        .setInitialState(DefinitionsVM.State())
                        .settings(DefinitionsVM.Settings(supportDslHint = false))
                        .setDeps(appComponent)
                        .build()
                        .definitionsDecomposeComponent()
                    BookReaderDecomposeComponent(
                        componentContext = context,
                        bookId = configuration.bookId,
                        definitions = definitions,
                        repository = appComponent.bookRepository(),
                        dictRepository = appComponent.dictRepository(),
                        cardsRepository = CardsRepository(appComponent.database()),
                        settings = appComponent.settings(),
                        nlpCore = appComponent.nlpCore(),
                        timeSource = appComponent.timeSource(),
                        analytics = appComponent.analytics(),
                    )
                }
                is MainDecomposeComponent.ChildConfiguration.ArticleConfiguration ->
                    DaggerArticleComposeComponent.builder()
                        .setComponentContext(context)
                        .setDeps(appComponent)
                        .setDefinitionsDeps(appComponent)
                        .setInitialState(configuration.state)
                        .build()
                        .articleDecomposeComponent()
                is MainDecomposeComponent.ChildConfiguration.CardSetConfiguration ->
                    DaggerCardSetComponent.builder()
                        .setComponentContext(context)
                        .setDeps(appComponent)
                        .setState(configuration.state)
                        .build()
                        .cardSetDecomposeComponent()
                is MainDecomposeComponent.ChildConfiguration.CardSetsConfiguration ->
                    DaggerCardSetsComponent.builder()
                        .setComponentContext(context)
                        .setState(configuration.state)
                        .setDeps(appComponent)
                        .build()
                        .cardSetsDecomposeComponent()
                is MainDecomposeComponent.ChildConfiguration.CardSetInfoConfiguration ->
                    DaggerCardSetInfoComponent.builder()
                        .setComponentContext(context)
                        .setInitialState(configuration.state)
                        .setDeps(appComponent)
                        .build()
                        .cardSetInfoDecomposeComponent()
                is MainDecomposeComponent.ChildConfiguration.TabsConfiguration ->
                    DaggerTabComposeComponent.builder()
                        .setComponentContext(context)
                        .setAppComponent(appComponent)
//                        .setWord("owl")
                        .build()
                        .tabDecomposeComponent()
                is MainDecomposeComponent.ChildConfiguration.AddArticleConfiguration ->
                    DaggerAddArticleComposeComponent.builder()
                        .setComponentContext(context)
                        .setConfiguration(configuration.state)
                        .setDeps(appComponent)
                        .build()
                        .addArticleDecomposeComponent()
                is MainDecomposeComponent.ChildConfiguration.FindArticleConfiguration ->
                    DaggerFindArticleComponent.builder()
                        .setComponentContext(context)
                        .setInitialState(configuration.state)
                        .setDeps(appComponent)
                        .build()
                        .findArticleDecomposeComponent()
                is MainDecomposeComponent.ChildConfiguration.LearningConfiguration ->
                    DaggerLearningComponent.builder()
                        .setState(configuration.state)
                        .setComponentContext(context)
                        .setDeps(appComponent)
                        .build()
                        .learningDecomposeComponent()
                is MainDecomposeComponent.ChildConfiguration.LearningSessionResultConfiguration ->
                    DaggerLearningSessionResultComponent.builder()
                        .setState(LearningSessionResultVM.State(configuration.results))
                        .setComponentContext(context)
                        .setDeps(appComponent)
                        .build()
                        .learningSessionResultDecomposeComponent()
                is MainDecomposeComponent.ChildConfiguration.DictConfigs ->
                    DaggerDictConfigsComponent.builder()
                        .setComponentContext(context)
                        .setDeps(appComponent)
                        .build()
                        .dictConfigsDecomposeComponent()
                is MainDecomposeComponent.ChildConfiguration.EmptyDialogConfiguration ->
                    Any()
                is MainDecomposeComponent.ChildConfiguration.CardSetJsonImportConfiguration ->
                    DaggerCardSetJsonImportComponent.builder()
                        .setComponentContext(context)
                        .setState(configuration)
                        .setDeps(appComponent)
                        .build()
                        .cardSetsDecomposeComponent()
                is MainDecomposeComponent.ChildConfiguration.DefinitionConfiguration ->
                    DaggerDefinitionsComposeComponent.builder()
                        .setComponentContext(context)
                        .setInitialState(configuration.state)
                        .settings(
                            DefinitionsVM.Settings(
                                needStoreDefinedWordInSettings = true,
                            )
                        )
                        .setDeps(appComponent)
                        .build()
                        .definitionsDecomposeComponent()
                is MainDecomposeComponent.ChildConfiguration.WebAuthConfiguration ->
                    TODO("Not supported")
            }

        }

    @JvmSuppressWildcards
    @Provides
    fun mainDecomposeComponent(
        componentContext: ComponentContext,
        mainDecomposeComponentFactory: (context: ComponentContext, configuration: MainDecomposeComponent.ChildConfiguration) -> Any
    ) : MainDecomposeComponent {
        return MainDecomposeComponentImpl(
            componentContext,
            childComponentFactory = mainDecomposeComponentFactory
        )
    }
}

