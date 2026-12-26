# Local Databases

The app stores its data in three SQLite databases managed with [SQLDelight](https://sqldelight.github.io/sqldelight/). The schemas live in [shared/src/commonMain/sqldelight](../shared/src/commonMain/sqldelight); migrations are in the same folders (`1.sqm` … `11.sqm` for MainDB). See also [repositories.md](repositories.md) and [workers.md](workers.md).

| Database | Package | Used for |
|---|---|---|
| MainDB | `sqldelight/main` | Card sets, cards with learning progress, articles with NLP sentences |
| MisspellingDB | `sqldelight/misspelling` | Misspelling corrections for the search suggestions |
| WordFrequencyDB | `sqldelight/wordfrequency` | Word frequency data (how common a word is) |

## MainDB

### DBCard — a learning card

| Column | Type | Notes |
|---|---|---|
| `id` | INTEGER PK | autoincrement |
| `date` | INTEGER | creation date |
| `term` | TEXT | the word or phrase |
| `partOfSpeech` | TEXT | enum: Undefined, Noun, Verb, Adjective, Adverb, Pronoun, Preposition, Conjunction, Interjection, Abbreviation, Exclamation, Determiner, PhrasalVerb |
| `transcription` | TEXT | nullable, historical name (a list) |
| `definitions` | TEXT (list) | |
| `synonyms`, `antonyms`, `examples`, `labels` | TEXT (list) | |
| `progressLevel` | INTEGER | spaced repetition level (0–6) |
| `progressLastMistakeCount` | INTEGER | mistakes since the last right answer |
| `progressLastLessonDate` | INTEGER | when the card was last learned |
| `definitionTermSpans`, `exampleTermSpans` | TEXT (list of span lists) | where the term appears in a definition/example, to hide it in exercises |
| `needToUpdateDefinitionSpans`, `needToUpdateExampleDefinitionSpans` | INTEGER | flags for [SpanUpdateWorker](workers.md) |
| `modificationDate` | INTEGER | changed on updates; the sync key |
| `creationId` | TEXT | client UUID, the sync identity of a new card |
| `remoteId` | TEXT | the id assigned by the backend on sync |
| `termFrequency` | REAL | −2 not yet computed, −1 unknown; local only, never synced |
| `audioFiles` | TEXT (list) | pronunciation files (JSON) |

Lists are stored as strings with a `|` divider (escaped with `\`); span lists use nested `#`/`$` dividers.

### DBCardSet — a card set

| Column | Type | Notes |
|---|---|---|
| `id` | INTEGER PK | autoincrement |
| `name` | TEXT | |
| `date` | INTEGER | creation date |
| `modificationDate` | INTEGER | the sync key |
| `creationId` / `remoteId` | TEXT | same sync identity pattern as cards |
| `infoDescription` | TEXT | |
| `infoSource` | TEXT | nullable source URL |
| `isAvailableInSearch` | INTEGER (bool) | whether other users can find the set in search |
| `tags` | TEXT (list) | |

### DBCardSetToCardRelation

`id` INTEGER PK, `setId` INTEGER, `cardId` INTEGER — links cards to sets (a card can belong to several sets).

### DBArticle — an imported article

| Column | Type | Notes |
|---|---|---|
| `id` | INTEGER PK | autoincrement |
| `name` | TEXT | title |
| `date` | INTEGER | |
| `style` | TEXT | JSON-encoded article style: paragraph and header spans |
| `link` | TEXT | nullable source URL |
| `isRead` | INTEGER (bool) | |

### DBNLPSentence — one row per article sentence

| Column | Type | Notes |
|---|---|---|
| `id` | INTEGER PK | |
| `articleId` | INTEGER | |
| `orderId` | INTEGER | position in the article |
| `text` | TEXT | the sentence |
| `tokens` | TEXT (list) | tokenization result |
| `tags` | TEXT (list) | part-of-speech tags (PENN) |
| `lemmas` | TEXT (list) | lemmatization result |
| `chunks` | TEXT (list) | chunk tags (B-NP, I-VP, …) |

Token spans are reconstructed from `text` + `tokens`.

### DBNote

`id` INTEGER PK, `date` INTEGER, `text` TEXT — a legacy notes feature, currently unused.

## MisspellingDB

Precomputed SymSpell delete-variants of the wordlist words, keyed by hash — the lookup table behind the "did you mean…?" search suggestions.

**Table `misspelling`**: `hash` INTEGER PK, `candidates` TEXT (list). Filled in the background on first launch (resumable, via WorkManager on Android); `upsert` merges candidate lists.

## WordcFrequencyDB

How common each English word is (a Wikipedia-based frequency list), used to show frequency level bars and to learn the most useful words first. The database is bundled with the app and can be replaced by a user-uploaded file from Settings.

**Table `wiki`**: `word` TEXT, `frequency` REAL.

From this data the app computes a frequency gradation: level thresholds (the first level covers ~400 words, then ×4 per level) which are persisted and used for the level bars.
