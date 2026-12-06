# App Features

Every screen of the app is a *feature*: a ViewModel that builds a list of view items from repository flows, plus a Compose UI. This page briefly describes what each feature does and where its code lives. See [android.md](android.md) for the overall architecture.

Feature code: [shared/src/commonMain/.../features](../shared/src/commonMain/kotlin/com/aglushkov/wordteacher/shared/features) (ViewModels), [shared/src/composeSharedMain/.../features](../shared/src/composeSharedMain/kotlin/com/aglushkov/wordteacher/shared/features) (UI), and Android-only pieces in [android_app/.../features](../android_app/src/main/java/com/aglushkov/wordteacher/android_app/features).

## Navigation

`MainDecomposeComponent` is the navigation root. It keeps a stack of full screens (`Tabs`, `Article`, `CardSet`, `CardSets`, `CardSetInfo`, `DictConfigs`) and a separate stack of dialogs (`AddArticle`, `FindArticle`, `Learning`, `LearningSessionResult`, `CardSetJsonImport`, `Definitions`, `WebAuth`). `TabDecomposeComponent` renders the bottom navigation with five tabs: Dashboard (Home), Articles, Card Sets (labeled "Learning"), Definitions and Settings.

## Dashboard (Home)

[Source](../shared/src/commonMain/kotlin/com/aglushkov/wordteacher/shared/features/dashboard)

The first screen: recent news headlines by category (tap to read in a browser, "+" to import into the app), new card sets shared by other users (download for offline learning), your card sets ready to learn, card set tags and the articles you've started but not finished. Data comes from the dashboard microservice ([api.md](api.md)) and is cached on disk for 15 minutes; read headlines and opened card sets are remembered so they can be marked as visited.

## Articles / Article / Add Article / Find Article

[Source](../shared/src/commonMain/kotlin/com/aglushkov/wordteacher/shared/features/articles) · [article](../shared/src/commonMain/kotlin/com/aglushkov/wordteacher/shared/features/article) · [add_article](../shared/src/commonMain/kotlin/com/aglushkov/wordteacher/shared/features/add_article) · [find_article](../shared/src/commonMain/kotlin/com/aglushkov/wordteacher/shared/features/find_article)

* **Articles** — the list of locally stored articles; deleting is supported; "+" opens the Find Article dialog.
* **Article** — the reader. Sentences are rendered as paragraphs; the screen annotates them reactively: learning progress underlines (thickness grows with the card's progress), part-of-speech highlights, NLP-detected phrases and dictionary words, with per-part-of-speech/dict filters. Tap a word to open its definitions in a bottom sheet (the part-of-speech filter is preselected from the word's NLP tag, the sentence is passed as a usage example); tap a highlighted phrase to see its meaning; long-press to look up a raw word. The reading position is persisted.
* **Add Article** — the import dialog: a form with title and text, prefilled from a shared URL or text; the content is downloaded/parsed and then processed by NLP (see [android.md](android.md)); optionally creates a card set linked to the article.
* **Find Article** — choose a source for a new article: paste a URL/text or pick one of the recent news headlines.

The common way to import an article is sharing it from a browser: `TextActionActivity` receives the share, detects a URL (or long text) and opens the Add Article screen prefilled.

## Definitions

[Source](../shared/src/commonMain/kotlin/com/aglushkov/wordteacher/shared/features/definitions)

A dictionary screen: search a word and see its definitions, transcriptions, audio pronunciations, examples, synonyms and antonyms. Live suggestions appear while typing (local dictionary prefix search, misspelling corrections, remote text search); a misspelled word shows a corrected option. Results are grouped by source (the built-in Word Teacher service, Yandex Dictionary, imported DSL dictionaries) or merged; each word shows a frequency-level indicator. The word history (last 300 words) is available, related words are clickable, and a word can be added to a card set right from here.

## Card Sets / Card Set / Card Set Info

[Source](../shared/src/commonMain/kotlin/com/aglushkov/wordteacher/shared/features/cardsets) · [cardset](../shared/src/commonMain/kotlin/com/aglushkov/wordteacher/shared/features/cardset) · [cardset_info](../shared/src/commonMain/kotlin/com/aglushkov/wordteacher/shared/features/cardset_info)

* **Card Sets** — your local card sets grouped by learning readiness (ready to learn / not ready / done) with progress bars, tag chips, remote card set search with download, and the create-new-set field.
* **Card Set** — the editor: cards with term, part of speech, transcriptions, definitions, labels, synonyms, antonyms, examples and audio files; add/remove fields, delete cards, play pronunciations. "Start learning" opens the learning flow. Writes are debounced (400 ms) and serialized through [workers.md](workers.md). Remote card sets of other users are opened read-only.
* **Card Set Info** — edit the metadata: name, description, source link (which can be imported as an article), tags and "available in search" (makes the set discoverable by other users; requires sign-in).
* **Card Set JSON Import** (debug builds) — create a local card set from pasted JSON, with an option to enrich cards from the dictionary service.

## Learning

[Source](../shared/src/commonMain/kotlin/com/aglushkov/wordteacher/shared/features/learning) (logic) · [android_app/.../features/learning](../android_app/src/main/java/com/aglushkov/wordteacher/android_app/features/learning) (UI)

The heart of the app: the spaced repetition training. Opened from a card set, the card sets list or the dashboard, and shown as a dialog.

### Session flow

1. Cards due for learning are selected from the database (a specific set, several sets, or all cards) — a card is due when its level isn't finished and the repetition interval since the last lesson has passed.
2. A `LearningSession` is built from up to **7 cards**, sorted by word frequency (the most frequently used English words are learned first) and shuffled.
3. A warm-up runs first — randomly a **Find the Match** or a **Test** session — and after it the **Typing** session always runs over all cards of the session.
4. The session results are shown (see below), and the loop repeats with the next portion of due cards until none remain.

### Exercises

* **Test** — a card's definitions, examples, synonyms and antonyms are shown with the term hidden, plus four term options; tap the correct one.
* **Find the Match** — terms and example sentences (with the term hidden) are shuffled; pair each term with its sentence. Matched pairs are colored; wrong pairs are deselected and retried.
* **Typing** — the card's info with the hidden term is shown and the term must be typed. Available help: reveal the next letter (a hint, at most 2; further hints count as a wrong answer), give up (reveals the term, counts as a wrong answer), play the pronunciation or open the word in Definitions (both count as a wrong answer so they can't be abused), and delete the card from the set.

### Progress (spaced repetition)

Each card has `CardProgress`: a level, the last mistake count and the last lesson date. A right answer in the Typing exercise raises the level; two mistakes in a row lower it. Levels map to progress percentages (0…90%) and to the interval before the card is due again: 0, 0, 8h, 8h, 16h, 16h, 24h. Progress is saved immediately after each answer (which also marks the card set for sync with the Space backend).

### Audio

Each challenge carries the word's audio files (played with ExoPlayer and cached on disk, so they work offline). When enabled (the speaker icon in the top bar), the pronunciation of the card you've just answered is played automatically.

## Learning Session Result

[Source](../shared/src/commonMain/kotlin/com/aglushkov/wordteacher/shared/features/learning_session_result)

The dialog after each session: every card with a right/wrong mark and its old→new progress; tapping a term opens Definitions; closing the dialog continues the learning loop.

## Settings

[Source](../shared/src/commonMain/kotlin/com/aglushkov/wordteacher/shared/features/settings)

Sign in/out with Google, Yandex ID, VK ID or Telegram (depending on the build flavor); upload a custom word frequency database; enable/disable file logging and share log files; reset the misspelling database; reset the shown hints; privacy policy and support email.

## Dictionary Configs

[Source](../shared/src/commonMain/kotlin/com/aglushkov/wordteacher/shared/features/dict_configs)

Manages the sources of word definitions: the built-in Word Teacher service, a Yandex Dictionary API key, imported offline DSL dictionaries, and downloadable dictionaries offered by the backend (with size, progress and version). New DSL files are picked via the system file picker, converted and validated on import. Configs are stored encrypted (Android Keystore).

## Web Auth

[Source](../shared/src/commonMain/kotlin/com/aglushkov/wordteacher/shared/features/webauth)

The OAuth dialog with an embedded browser, used for the Google sign-in flow: the consent page is shown, the redirect is intercepted and the code is exchanged for tokens, which are then exchanged for Word Teacher session tokens (see [api.md](api.md)).
