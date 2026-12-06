# service_cardsets: Mongo Collections

[← backend.md](../backend.md) · [api.md](../api.md)

service_cardsets owns the `cardSets` database.

## cardSets.cardSets

A document per card set, with all cards embedded. This is the authoritative copy of a user's card sets used by the sync API (push/pull).

| Field | Type | Meaning |
|---|---|---|
| `_id` | ObjectID | card set id |
| `name` | string | |
| `tags` | array of strings | user tags, original case |
| `cards` | array of sub-documents | embedded cards, see below |
| `userId` | ObjectID | owner user id |
| `creationDate` / `modificationDate` | DateTime | sync timestamps; `modificationDate` is the delta-sync key |
| `creationId` | string | client-generated deduplication id |
| `isDeleted` | bool | soft delete, set together with a new `modificationDate` so deletions sync too |
| `info` | sub-document | `{description: string, source: string|null}` |
| `isAvailableInSearch` | bool | whether the set is indexed for search by other users |

### Embedded card

| Field | Type | Meaning |
|---|---|---|
| `_id` | ObjectID | card id |
| `term` | string | the word or phrase |
| `transcription` | string | deprecated, kept for compatibility |
| `transcriptions` | array of strings | |
| `audioFiles` | array | `{url, accent?, transcription?, text?}` |
| `partOfSpeech` | int | 0..12 (see [api.md](../api.md#common-data-types)) |
| `definitions`, `labels`, `synonyms`, `antonyms`, `examples` | array of strings | |
| `definitionTermSpans` / `exampleTermSpans` | array of span arrays | `{start: int, end: int}` — where the term is hidden in exercises |
| `userId` | ObjectID | |
| `creationId` | string | client-generated id |
| `progress` | sub-document | `{currentLevel: int, lastMistakeCount: int, lastLessonDate: string}` — the learning progress travels with the card |
| `creationDate` / `modificationDate` | DateTime | |
| `needToUpdateDefinitionSpans` / `needToUpdateExampleSpans` | bool | |

### Indexes

| Name | Key | Purpose |
|---|---|---|
| `tags_index` | `{tags: -1}` | tag counting for the dashboard |

Pushes run in a Mongo transaction (write concern majority) guarded by a per-user mutex.
