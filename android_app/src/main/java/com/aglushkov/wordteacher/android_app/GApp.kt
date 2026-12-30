package com.aglushkov.wordteacher.android_app

import android.app.Application
import co.touchlab.kermit.CommonWriter
import co.touchlab.kermit.Severity
import co.touchlab.kermit.StaticConfig
import android.util.Log
import androidx.work.Configuration
import com.aglushkov.wordteacher.android_app.di.AppComponent
import com.aglushkov.wordteacher.android_app.di.AppComponentOwner
import com.aglushkov.wordteacher.android_app.di.DaggerAppComponent
import com.aglushkov.wordteacher.android_app.di.GeneralModule
import com.aglushkov.wordteacher.android_app.general.ActivityVisibilityResolver
import com.aglushkov.wordteacher.android_app.general.RouterResolver
import com.aglushkov.wordteacher.android_app.helper.TelegramLoginInitializer
import com.aglushkov.wordteacher.android_app.tasks.CompositeWorkerFactory
import com.aglushkov.wordteacher.shared.analytics.Analytics
import com.aglushkov.wordteacher.shared.general.FileLogger
import com.aglushkov.wordteacher.shared.general.Logger
import com.aglushkov.wordteacher.shared.general.e
import com.aglushkov.wordteacher.shared.general.setAnalytics
import com.aglushkov.wordteacher.shared.model.nlp.NLPCore
import com.aglushkov.wordteacher.shared.repository.db.WordFrequencyDatabase
import com.aglushkov.wordteacher.shared.repository.suggestion.SymSpellRepository
import com.aglushkov.wordteacher.shared.repository.worddefinition.WordDefinitionRepository
import com.aglushkov.wordteacher.shared.tasks.Task
import com.aglushkov.wordteacher.shared.workers.DatabaseCardWorker
import com.vk.id.VKID
import io.ktor.client.plugins.cookies.CookiesStorage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.Channel.Factory.UNLIMITED
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

class GApp: Application(), AppComponentOwner, ActivityVisibilityResolver.Listener, Configuration.Provider {
    override lateinit var appComponent: AppComponent
    private val mainScope = CoroutineScope(Dispatchers.Main + SupervisorJob())

    @Inject lateinit var nlpCore: NLPCore
    @Inject lateinit var routerResolver: RouterResolver
    @Inject lateinit var activityVisibilityResolver: ActivityVisibilityResolver

    @Inject
    lateinit var workerFactory: CompositeWorkerFactory

    // declare here to force initialization on startup (main process only)
    @Inject lateinit var analytics: Analytics
    @Inject lateinit var databaseCardWorker: DatabaseCardWorker
    @Inject lateinit var cookieStorage: CookiesStorage
    @Inject lateinit var freqDb: WordFrequencyDatabase
    @Inject lateinit var wordDefinitionRepository: WordDefinitionRepository
    @Inject lateinit var fileLogger: FileLogger
    @Inject lateinit var tasks: Array<Task>
    @Inject lateinit var symSpellRepository: SymSpellRepository
    @Inject lateinit var telegramLoginInitializer: TelegramLoginInitializer

    override fun onCreate() {
        super.onCreate()

        appComponent = DaggerAppComponent.builder()
            .generalModule(GeneralModule(this))
            .build()
        appComponent.injectApplication(this)

        Logger.setAnalytics(analytics)
        Logger().setupDebug(
            StaticConfig(
                Severity.Verbose,
                buildList {
                    if (appComponent.isDebug()) {
                        add(CommonWriter())
                    }
                    add(fileLogger)
                }
            )
        )
        VKID.init(this)

        routerResolver.attach()
        activityVisibilityResolver.listener = this
        activityVisibilityResolver.attach()

        appComponent.connectivityManager().checkNetworkState()

        mainScope.launch(Dispatchers.IO) {
            try {
                appComponent.bookImportRepository().reconcile()
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Logger.e("Book storage reconciliation failed: ${error.message}", "GApp")
            }
        }

        mainScope.launch(Dispatchers.IO) {
            launch {
                telegramLoginInitializer.load(Unit).collect()
            }

            val taskChannel = Channel<Task>(UNLIMITED)
            launch {
                taskChannel.receiveAsFlow().collect {
                    launch {
                        it.run(taskChannel)
                    }
                }
            }
            tasks.onEach {
                launch {
                    it.run(taskChannel)
                }
            }
        }
    }

    override fun onFirstActivityStarted() {
        appComponent.connectivityManager().register()
    }

    override fun onLastActivityStopped() {
        appComponent.connectivityManager().unregister()
    }

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setDefaultProcessName(packageName)
            .apply {
                if(BuildConfig.DEBUG) {
                    setMinimumLoggingLevel(Log.DEBUG)
                }
            }
            .setWorkerFactory(workerFactory)
            .build()
}
