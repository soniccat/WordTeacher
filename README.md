# Word Teacher

![logo](./docs/images/logo.png)

Word Teacher is your personal English vocabulary tutor. Read real articles, tap the words you don't know, and turn them into card sets you will actually remember — thanks to spaced repetition, audio pronunciations, and smart phrase highlighting.

The project consists of three parts:

* **Android app** — the app you install on your phone ([Google Play](https://play.google.com/store/apps/details?id=com.aglushkov.wordteacher)).
* **Backend** — a set of small server applications the app talks to (news, card set sharing, word definitions, account sync). It's fully self-hosted: anyone can run it on their own machine.
* **Web deletion page** — a simple web page for deleting your account, as required by Google Play.

This page describes the app features in plain words. If you're a developer and want the technical details, jump to [Technical documentation](#technical-documentation) below.

## A few words before we start

* **Card** — a word or phrase with its definitions, synonyms, and examples. Word Teacher tracks your learning progress for each card separately. When a word has several very different meanings, it's better to create a card for each meaning.
* **Card Set** — a list of cards grouped by a topic. A card set can have a description and a source link.
* **Article** — a text you read in the app (usually a news article shared from a browser). While reading, you tap unfamiliar words to learn them.
* **Space** — your Word Teacher account. If you sign in, your card sets are stored in the cloud and synchronized between your devices, and your shared card sets can be found by other users.

## What is spaced repetition?

Word Teacher schedules each card at increasing intervals and shows a word exactly when you are about to forget it. This scientifically proven method moves words into long-term memory far better than plain cramming.

## Read & Learn

<img width="256" height="455" alt="wordteaher" src="./docs/screens/home.jpg" />

Open the Home screen to discover recent articles and new card sets shared by other users — pick what you find interesting and save it for offline learning. The Home screen also gathers your own card sets and the articles you have started but not finished, so you can jump right back in.

While reading, tap any unfamiliar word to create your own card set, or tap a highlighted phrase to see a detailed explanation with examples. You can also share articles directly from your favorite browser into the app.

## Three types of exercises

|Test exercise|Find the Match exercise|Typing exercise|
|-----:|-----------|--|
| <img width="256" height="455" alt="wordteaher" src="./docs/screens/learning-test.jpg" /> | <img width="256" height="455" alt="wordteaher" src="./docs/screens/learning-match.jpg" /> | <img width="256" height="455" alt="wordteaher" src="./docs/screens/learning-typing.jpg" /> |

* **Test** — choose the correct definition from four options.
* **Find the Match** — sentences with gaps are provided alongside words. Select the correct word to fill the gap.
* **Typing** — view the definition and try to recall and type the correct word.

The "Test" and "Find the Match" exercises serve as a warm-up. However, the progress of each card only updates after completing the "Typing" exercise. If your answer is correct, progress increases; otherwise, it decreases.

## Audio pronunciations

Most words and phrases come with audio pronunciations. After you type a correct answer, the word is pronounced automatically — you can turn this off with the audio icon in the top bar. During an exercise, you can also play a pronunciation or look a word up in a dictionary, and it won't count as a wrong answer. Audio files are cached locally, so they work offline too.

## Smart highlighting

<img width="256" height="455" alt="wordteaher" src="./docs/screens/article.jpg" />

The app automatically highlights popular phrases, phrasal verbs, and idioms in articles. Tap on any highlighted phrase to see a detailed explanation with examples. Misspelled a word in search? You will see a corrected option.

## Card Sets: discover, create, and share

| Pre-made card sets | Your card sets with progress |
|-----:|-----------|
| <img width="256" height="455" alt="wordteaher" src="./docs/screens/cardsets-explore.jpg" /> | <img width="256" height="455" alt="wordteaher" src="./docs/screens/cardsets-progress.jpg" /> |

Browse pre-made card sets and find them by tags, or create and share your own. Tags appear on the main screen and in search, making it easy to find exactly what you want to learn. See word counts at a glance, edit tags on the card set editing screen, and even delete a card while learning. New card sets are added regularly — stay tuned.

## Dictionaries

<img width="256" height="455" alt="wordteaher" src="./docs/screens/definitions.jpg" />

* Import your textual DSL dictionary in dsl, dsl.dz, and dsl.gz formats (UTF-16 and gzip encodings supported). Its content appears in word definitions, and its phrases are automatically highlighted in articles. Parts of speech and labels are imported automatically.
* Download DSL dictionaries directly from the Settings screen — more dictionaries are coming soon.
* Add your Yandex Dictionary API token to fetch additional word definitions.
* Synonyms and antonyms are shown right on word cards and on the Words screen.

## Sync Across Devices

Sign in with Google, Yandex ID, VK ID, or Telegram to keep your card sets synchronized across all your devices.

## More features

* A sample card set and article are created on first launch so you can try the app right away.
* Everything you download is stored locally — learn anywhere, anytime, even without a network.
* Modern edge-to-edge design with dark mode, smooth animations, and helpful hints on the main screens.

## Technical documentation

![logo](./docs/images/tech-stack.jpg)

* [Android app](docs/android.md) — project structure of the mobile app, with details in [features](docs/features.md), [repositories](docs/repositories.md), [workers](docs/workers.md) and the [local database](docs/database.md).
* [Backend](docs/backend.md) — how the self-hosted backend is organized, per-microservice details, [MongoDB collections](docs/backend.md#data-storage) and the [public API reference](docs/api.md).
* [Web deletion page](docs/frontend.md) — the account deletion web page.
* [AI skills](docs/skills.md) — automation skills used when developing the project with AI agents.
