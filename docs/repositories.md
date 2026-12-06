# Repositories

Repositories are the data layer of the app: they load and store data and expose Kotlin flows for subscribing. Most of them live in [shared/src/commonMain/.../repository](../shared/src/commonMain/kotlin/com/aglushkov/wordteacher/shared/repository) and are provided by the shared Dagger module. See also [database.md](database.md) (local storage) and [workers.md](workers.md) (how writes are scheduled).

## Articles

| Repository | What it does |
|---|---|
| `ArticlesRepository` | List of local articles; reading positions; `createArticle()` runs the full import pipeline (normalize text, detect headers, NLP-process each sentence, save to the DB) |
| `ArticleRepository` | Loads one article with its NLP sentences; marks it read/unread |
| `ArticleParserRepository` | Downloads a URL and extracts the article text from HTML (Jsoup), stripping navigation/menus/ads |

## Card sets

| Repository | What it does |
|---|---|
| `CardSetsRepository` | All local card sets with progress; create/insert/remove sets, add cards |
| `CardSetRepository` | One card set with its cards (local or remote — remote sets are fetched by id from the backend) |
| `CardsRepository` | All cards (used to annotate articles with learning progress) |
| `CardSetSearchRepository` | Remote card set search; hides sets you've already added |
| `CardEnricher` | Fills missing card data (transcriptions, audio, part of speech) from the dict service and NLP |

## Dictionaries

| Repository | What it does |
|---|---|
| `DictRepository` | Loads local dictionaries (`.dsl` → DSL dict, `.wordlist` → word list dict) with in-memory radix-tree indexes; prefix search for live suggestions; `define()` across all dicts |
| `RemoteDictRepository` | Lists and downloads the offline dictionaries offered by the backend, with progress |
| `ConfigRepository` | Word-definition service configs (WordTeacher/Yandex), stored encrypted |
| `ServiceRepository` / `WordTeacherWordServiceFactory` | Builds definition services from the saved configs |

## Word definitions and suggestions

| Repository | What it does |
|---|---|
| `WordDefinitionRepository` | Defines a word across all configured services and local dicts; per-word state flows |
| `WordDefinitionHistoryRepository` | History of the looked-up words (last 300) |
| `SuggestionRepository` | Search suggestions: dict prefix entries + misspelling corrections + remote text search |
| `SymSpellRepository` | Spelling corrections: fills and queries the misspelling database (SymSpell delete-variants of the wordlist) |

## Space (the backend account)

| Repository | What it does |
|---|---|
| `SpaceAuthRepository` | Sign-in per network (Google/VK ID/Yandex ID/Telegram): exchanges the network token for Word Teacher tokens, persists them encrypted, reauthorization and sign-out |
| `DashboardRepository` | The dashboard (home screen) response from the backend, cached on disk for 15 minutes |
| `CardSetTagRepository` / `ReadHeadlineRepository` / `ReadCardSetRepository` | Card set tags from the dashboard; histories of read headlines and opened card sets |

## Infrastructure

| Repository | What it does |
|---|---|
| `AppDatabase` | Wrapper of the main SQLite database (see [database.md](database.md)) |
| `WordFrequencyDatabase` | Word frequency data; computes the frequency gradation used for level bars and learning order |
| `MisspellingDatabase` | Misspelling candidates for the SymSpell lookups |
| `DatabaseDriverFactory` | Creates the SQLDelight drivers for each database |
| `DeviceIdRepository` | Generates and persists the device id sent as `X-Device-Id` |
| `ClipboardRepository` | Clipboard state |
| `LogsRepository` | File logging settings and the list of log files |
| `HistoryRepository` | The base class for the file-based LRU histories |
| `ToggleRepository` | Remote feature flags (e.g. switching the API top-level domain) |
| `CardLoader` | Loads cards by ids with retry support |
