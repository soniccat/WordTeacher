# Android App

The mobile app is the main product of the project. It's available on [Google Play](https://play.google.com/store/apps/details?id=com.aglushkov.wordteacher) and its user-facing features are described in the [main README](../README_NEW.md). This page is about the code.

See also: [features.md](features.md) (app features/screens), [repositories.md](repositories.md) (data layer), [workers.md](workers.md) (background work), [database.md](database.md) (local SQLite databases).

## Project layout

The app is built with [Kotlin Multiplatform](https://kotlinlang.org/docs/multiplatform.html) to share most of the logic between platforms. Two modules:

| Module | Purpose |
|---|---|
| [shared](../shared) | All the business logic and UI: features (ViewModels), repositories, workers, services, Compose screens |
| [android_app](../android_app) | The Android application: entry points, platform implementations, Android-only features (learning screens), build flavors |

The `shared` module has two active source sets (a desktop target exists in the code but is not currently supported):

| Source set | Contains |
|---|---|
| `shared/src/commonMain` | Platform-independent code: features, repositories, workers, models, service APIs |
| `shared/src/composeSharedMain` | Compose Multiplatform UI and the shared Dagger DI graph (used by Android and desktop) |
| `shared/src/androidMain` | Android implementations of platform interfaces: NLP, HTML parsing, audio, analytics, database drivers |

## Architecture

* **MVVM with unidirectional data flow**. Every screen is a *feature*: a ViewModel builds a list of view items (`List<BaseViewItem<*>>`, one item per cell in a `LazyColumn`) from repository flows. Features live in [shared/src/commonMain/.../features](../shared/src/commonMain/kotlin/com/aglushkov/wordteacher/shared/features), their UI in [shared/src/composeSharedMain/.../features](../shared/src/composeSharedMain/kotlin/com/aglushkov/wordteacher/shared/features).
* **Resource wrapper**. Loadable data is wrapped into [Resource](../shared/src/commonMain/kotlin/com/aglushkov/wordteacher/shared/general/resource/Resource.kt) (Uninitialized/Loading/Loaded/Error, with progress and retry) and transformed with `map`, `merge`, `updateData` etc. all over the app. Simple repositories are created with `buildSimpleResourceRepository`.
* **Navigation** with [Decompose](https://github.com/arkivanov/Decompose): the root `MainDecomposeComponent` keeps a stack of screens plus a separate stack of dialogs, configurations are `@Serializable` so state survives process death.
* **DI with Dagger2** (compile-time dependency checking). The shared graph is in `SharedAppModule` (composeSharedMain); Android additions (platform controllers, startup tasks, workers multibinding) are in `android_app/di`. Every feature screen has its own Dagger component built when the screen is created.
* **Networking with Ktor**: backend API clients live in [shared/src/commonMain/.../service](../shared/src/commonMain/kotlin/com/aglushkov/wordteacher/shared/service) and [apiproviders](../shared/src/commonMain/kotlin/com/aglushkov/wordteacher/shared/apiproviders), sending `X-Device-Id`, `X-Device-Type`, `X-Access-Token` and `X-App-Version` headers (see [api.md](api.md)).

## android_app structure

Root: [android_app/src/main/java/com/aglushkov/wordteacher/android_app](../android_app/src/main/java/com/aglushkov/wordteacher/android_app)

| Folder | Purpose |
|---|---|
| `di/` | Root Dagger components and modules: `AppComponent`, `AppModule` (platform providers, startup tasks), `GeneralModule`, `CustomWorkerModule` (WorkManager multibinding) |
| `features/` | Android-only feature pieces: **learning** and **learning_session_result** UIs, `add_article` (content-provider extraction), `textaction` (share/text-selection flow), `settings` (log sharing) |
| `general/` | Android plumbing: `SecureCodec` (Android Keystore encryption for stored configs and auth tokens), activity visibility, views |
| `helper/` | Platform implementations of shared interfaces: Google/VK/Yandex/Telegram auth controllers, file open controller, link/email openers |
| `repository/` | Android-specific repositories (e.g. notification permission) |
| `tasks/` | WorkManager workers: `FillMisspellingDBWorker` with a custom Dagger-aware worker factory |
| `worker/` | `FillMisspellingDBControllerImpl` — schedules the misspelling DB fill via WorkManager |
| `GApp.kt` | Application class: builds the DI graph, initializes logging, analytics and VK/Telegram SDKs, runs startup tasks |
| `MainActivity.kt` | Main activity and `Router`: renders the Compose UI (root stack + dialogs + snackbar), binds platform controllers, handles bottom tabs |
| `TextActionActivity.kt` | Handles text shared from other apps: `ACTION_PROCESS_TEXT`/`ACTION_SEND` — a URL or long text opens the Add Article screen, a selected word opens Definitions |

### Startup

`GApp` runs an ordered queue of startup tasks (defined in `AppModule.startupTasks`):

1. `CopyDictTask` — copies the bundled `words.wordlist` (~3 MB, [android_app/src/main/res/raw/words.wordlist](../android_app/src/main/res/raw/words.wordlist)) into the app's files dir when its version changes, and reimports the dictionaries.
2. `LoadNLPCoreTask` — loads the OpenNLP models (sentence detector, tokenizer, POS tagger, lemmatizer, chunker).
3. `AddArticleSampleTask` / `AddCardSetSampleTask` — insert a sample article and a sample card set on first launch.

### Build flavors

Two flavors (dimension `auth`): `full` (Google + Telegram sign-in, international support email) and `rustore` (Google/Telegram disabled, Russian support email).

## NLP and article processing

Articles are processed locally with [Apache OpenNLP](https://opennlp.apache.org/): text is normalized, split into sentences, tokenized, POS-tagged, lemmatized and chunked. The results are stored in the local database (see [database.md](database.md)) and used to:

* preselect the right part-of-speech filter when you tap a word in an article,
* detect noun phrases and skip them while looking up multi-word phrases — e.g. this approach detects the `turn off` phrase in "Turn the light **off**",
* find where a card's term appears inside its definitions and examples, so the term can be hidden during learning exercises.

The `words.wordlist` file is loaded into an in-memory [radix tree](../shared/src/commonMain/kotlin/com/aglushkov/wordteacher/shared/repository/dict/Trie.kt) on launch: it powers phrase highlighting in articles and live search suggestions. Word definitions come from the dict microservice or imported DSL dictionaries, so no offline dictionary is needed for highlighting (a network connection is required).

## Design system

Main colors: [Theme.kt](../shared/src/composeSharedMain/kotlin/com/aglushkov/wordteacher/shared/compose/Theme.kt)
Redesigned version of shared UI components: [redesign](../shared/src/composeSharedMain/kotlin/com/aglushkov/wordteacher/shared/general/views/redesign)
Old shared UI components: [views](../shared/src/composeSharedMain/kotlin/com/aglushkov/wordteacher/shared/general/views)

Don't use color constant from Main colors in composables. Don't create new TextStyle in composables.
Take colors from LocalExtendedColors.current. Take TextStyle from LocalAppTypography.current. If there're no available, add new in ExtendedColors / AppTypography.

## Where to go next

* [features.md](features.md) — every app screen and the learning flow with spaced repetition.
* [repositories.md](repositories.md) — the data layer.
* [workers.md](workers.md) — background work: sync, database writing, span computation.
* [database.md](database.md) — the three local SQLite databases.
