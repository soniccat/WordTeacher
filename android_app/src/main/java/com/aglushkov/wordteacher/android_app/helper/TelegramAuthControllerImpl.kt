package com.aglushkov.wordteacher.android_app.helper

import androidx.activity.ComponentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import com.aglushkov.wordteacher.shared.general.auth.NetworkAuthData
import com.aglushkov.wordteacher.shared.general.auth.TelegramAuthController
import com.aglushkov.wordteacher.shared.general.auth.TelegramAuthData
import com.aglushkov.wordteacher.shared.general.extensions.collectUntilDone
import com.aglushkov.wordteacher.shared.general.extensions.collectUntilDoneForVersion
import com.aglushkov.wordteacher.shared.general.extensions.collectWhileLoading
import com.aglushkov.wordteacher.shared.general.extensions.takeUntilLoadedOrErrorForVersion
import com.aglushkov.wordteacher.shared.general.resource.Resource
import com.aglushkov.wordteacher.shared.general.resource.isLoaded
import com.aglushkov.wordteacher.shared.general.resource.isLoadedOrError
import com.aglushkov.wordteacher.shared.general.resource.isLoading
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.telegram.login.TelegramLogin
import java.lang.ref.WeakReference

class TelegramAuthControllerImpl(
    private val telegramLoginInitializer: TelegramLoginInitializer,
): TelegramAuthController {
    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private var authJob: Job? = null
    private var cancelJob: Job? = null
    private var isHandleLoginResponseInProgress = false

    private var weakActivity: WeakReference<ComponentActivity>? = null
    private var authDataState: MutableStateFlow<Resource<NetworkAuthData>> =
        MutableStateFlow(Resource.Uninitialized())
    override var authDataFlow: StateFlow<Resource<NetworkAuthData>> = authDataState

    fun bind(activity: ComponentActivity) {
        this.weakActivity = WeakReference(activity)

        // treat coming back as cancellation after delay
        activity.lifecycle.addObserver(object: LifecycleEventObserver{
            override fun onStateChanged(
                source: LifecycleOwner,
                event: Lifecycle.Event
            ) {
                if (event == Lifecycle.Event.ON_RESUME || event == Lifecycle.Event.ON_START) {
                    if (authJob != null && !isHandleLoginResponseInProgress) {
                        cancelJob?.cancel()
                        cancelJob = scope.launch {
                            delay(3000)
                            authJob?.cancel(CancellationException())
                        }
                    }
                }
            }
        })

        activity.addOnNewIntentListener { it ->
            it.data?.let { uri ->
                if (authJob?.isActive == true && telegramLoginInitializer.matchesRedirect(uri)) {
                    cancelJob?.cancel()
                    cancelJob = null
                    isHandleLoginResponseInProgress = true
                    TelegramLogin.handleLoginResponse(
                        uri,
                        onSuccess = { loginData ->
                            authDataState.value = Resource.Loaded(
                                TelegramAuthData(token = loginData.idToken)
                            )
                            isHandleLoginResponseInProgress = false
                        }, onError = { error ->
                            authDataState.value = Resource.Error(
                                RuntimeException("Login failed: ${error.message}"),
                                canTryAgain = true,
                            )
                            isHandleLoginResponseInProgress = false
                        }
                    )
                }
            }
        }
    }

    override suspend fun signIn(): Resource<NetworkAuthData> {
        val initialization = telegramLoginInitializer.collectUntilDoneForVersion()
        if (initialization is Resource.Error) {
            val error = initialization.copyWith<NetworkAuthData>(null)
            authDataState.value = error
            return error
        }

        launchSignIn()
        authDataState.collectWhileLoading()
        return authDataState.value
    }

    private fun launchSignIn() {
        val safeActivity = weakActivity?.get() ?: return
        if (authDataState.value.isLoading()) {
            return
        }

        authDataState.value = Resource.Loading()
        authJob?.cancel()
        authJob = scope.launch {
            TelegramLogin.startLogin(safeActivity)
            authDataState.collectWhileLoading()
        }

        authJob?.invokeOnCompletion { e ->
            if (e != null && !authDataState.isLoaded()) {
                authDataState.update {
                    if (e is CancellationException) {
                        Resource.Uninitialized()
                    } else {
                        Resource.Error(e)
                    }
                }
            }
            authJob = null
        }
    }

    override fun launchSignOut() {
        authDataState.update { Resource.Uninitialized() }
    }
}
