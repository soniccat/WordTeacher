# Backend API Reference

This document describes all public HTTP API contracts of the Word Teacher backend microservices: what each endpoint does, what it accepts as input and what it returns.

- [General conventions](#general-conventions)
- [service_auth](#service_auth)
- [service_cardsets](#service_cardsets)
- [service_cardsetsearch](#service_cardsetsearch)
- [service_dict](#service_dict)
- [service_articles](#service_articles)
- [service_dashboard](#service_dashboard)

## General conventions

All services are Go HTTP servers (gorilla/mux) placed behind an nginx API gateway. Each service also exposes `GET /metrics` for Prometheus monitoring (internal, not documented below).

| Service | Gateway location | Default port |
|---|---|---|
| service_auth | `/api/auth` | 4000 |
| service_cardsets | `/api/cardsets` (plus gRPC 5001) | 4001 |
| service_cardsetsearch | `/api/cardsets/search` | 4002 |
| service_dict | `/api/dict`, `/api/v[1-9]/dict` | 4003 |
| service_articles | `/api/v1/headlines` (plus gRPC 5004) | 4004 |
| service_dashboard | `/api/v[1-9]/dashboard` | 4005 |

### Response envelope

Every response body is JSON wrapped in gzip (`Content-Type: application/json; charset=utf-8`, `Content-Encoding: gzip`):

```json
// success
{"status": "ok", "value": { /* payload */ }}

// error
{"status": "error", "value": {"message": "<error message>"}}
```

An error response uses the corresponding HTTP status code (400 for invalid input, 401 for authorization problems, 409 for conflicts, 500 for internal errors).

### Common headers

| Header | Meaning | Required |
|---|---|---|
| `X-Device-Id` | Unique device identifier | On auth and sync endpoints |
| `X-Device-Type` | `android` or `desktop` | On auth and sync endpoints |
| `X-App-Version` | Client application version | On auth endpoints |
| `X-Access-Token` | Word Teacher access token | On authenticated endpoints |

### Sessions and authentication

- The `session` cookie (managed by [scs](https://github.com/alexedwards/scs)) is set by the auth service and stored in Redis; the session lifetime is 8 days.
- The auth service generates Word Teacher's own tokens: an **access token** (1 hour lifetime) and a **refresh token** (3 days lifetime). Both are random UUIDs, not JWTs.
- Endpoints marked **auth: required** below validate the session cookie, the `X-Access-Token`, `X-Device-Id` and `X-Device-Type` headers (they all must match the session) and that the access token isn't expired. On mismatch, `401` is returned.
- Endpoints marked **auth: optional** don't require a session (the result of validation, when present, is only used for logging).

### Common data types

Dates are RFC 3339 (UTC), e.g. `2026-11-15T07:23:26Z`. Ids are MongoDB ObjectID hex strings (24 hex chars); an invalid id returns `400`.

#### CardSet

Used by cardsets, cardsetsearch and dashboard services.

```
id                  string      // ObjectID hex; "" for a new or anonymous card set
name                string
tags                []string
cards               []*Card     // full cards; omitted in "short" versions
terms               []string    // card terms; present instead of cards in "short" versions
userId              string      // ObjectID hex of the owner
creationDate        string      // RFC 3339
modificationDate    string      // RFC 3339
creationId          string      // client-generated UUID, used for deduplication
info                CardSetInfo
isAvailableInSearch bool        // whether the card set is visible in search

CardSetInfo {
  description string
  source      *string           // source url
}
```

#### Card

```
id                          string        // ObjectID hex; "" for a new card
term                        string
transcription               *string       // deprecated
transcriptions              []string
audioFiles                  []AudioFile   // pronunciation files
partOfSpeech                PartOfSpeech  // uint8 enum, see below
definitions                 []string
labels                      []string
synonyms                    []string
antonyms                    []string
examples                    []string
definitionTermSpans         [][]Span      // term occurrences inside definitions
exampleTermSpans            [][]Span      // term occurrences inside examples
userId                      string
creationId                  string        // client-generated UUID
progress                    *CardProgress
creationDate                string        // RFC 3339
modificationDate            string        // RFC 3339
needToUpdateDefinitionSpans bool
needToUpdateExampleSpans    bool

AudioFile     { url string; accent *string; transcription *string; text *string }
Span          { start int; end int }
CardProgress  { currentLevel int; lastMistakeCount int; lastLessonDate string }
```

#### PartOfSpeech

`0` Undefined, `1` Noun, `2` Verb, `3` Adjective, `4` Adverb, `5` Pronoun, `6` Preposition, `7` Conjunction, `8` Interjection, `9` Abbreviation, `10` Exclamation, `11` Determiner, `12` PhrasalVerb.

#### Dictionary word (dict service, v2/v3)

```
Word {
  term           string
  transcriptions []string
  audioFiles     []WordAudioFile
  defPairs       []DefPair
}

WordAudioFile { url string; accent *string; transcription *string; text *string }
DefPair       { partOfSpeech PartOfSpeech; defEntries []DefEntry }
DefEntry      { definition Definition; examples []string; synonyms []string; antonyms []string }
Definition    { value string; labels []string }
```

---

## service_auth

Handles client authorization and account management. See [backend.md](backend.md) for the internal structure and [mongo_auth.md](backend/mongo_auth.md) for stored data.

### POST /api/auth/social/{networkType}

**Description**: Validates social-network credentials and, if valid, generates a new access/refresh token pair. Creates the user if it doesn't exist yet and stores the tokens in the session (the `session` cookie is set on the response).

**Input**:
- Path parameter `networkType`: one of `google`, `vkid`, `yandexid`, `telegram`.
- Headers (required): `X-Device-Id`, `X-Device-Type`, `X-App-Version`.
- Body:

```json
{ "token": "<network specific token>" }
```

The token is validated differently per network: Google ID token (audience is chosen by `X-Device-Type`), VK access token (`secure.checkToken`), Yandex OAuth token (`login.yandex.ru/info`), Telegram JWT (validated against Telegram JWKS).

**Output** (200):

```json
{
  "token": { "accessToken": "...", "refreshToken": "..." },
  "user": { "id": "<user ObjectID hex>", "networkType": "google" }
}
```

**Errors**: 400 (invalid networkType, missing headers, malformed body), 401 (invalid network token), 500 (storage errors).

### POST /api/auth/social/{networkType}/delete

**Description**: Validates a social-network token and requests deletion of the associated account. Used by the [web account-deletion page](frontend.md). Unlike the auth endpoint, it doesn't create a missing user. The response always has `Access-Control-Allow-Origin: *` so the page can call it from any origin.

**Input**: same as `POST /api/auth/social/{networkType}` (path `networkType`, headers `X-Device-Id`, `X-Device-Type`, `X-App-Version`, body `{"token": "..."}`). Not wrapped in session middleware.

**Output** (200):

```json
{ "user": { "id": "<user ObjectID hex, empty if the user doesn't exist>", "networkType": "google" } }
```

**Errors**: 400, 401 (invalid token), 500.

### POST /api/auth/refresh

**Description**: Refreshes the access/refresh token pair. Validates that the session is alive, the refresh token from the body matches the unexpired session refresh token, and the access token and device match the session, then generates and stores a new token pair.

**Input**:
- Cookie: `session` (required).
- Headers (required): `X-Device-Id`, `X-Device-Type`, `X-App-Version`.
- Body:

```json
{ "accessToken": "...", "refreshToken": "..." }
```

**Output** (200):

```json
{ "accessToken": "...", "refreshToken": "..." }
```

**Errors**: 400 (missing headers/cookie, malformed body), 401 (expired or mismatched tokens), 500.

---

## service_cardsets

Manages card set synchronization. See [backend.md](backend.md) and [mongo_cardsets.md](backend/mongo_cardsets.md).

### POST /api/cardsets/push

**Description**: Writes the passed card sets to the database, treating them as the most recent data (like a git push). Card sets without `id` but with `creationId` are inserted (or update an existing set found by `creationId`); card sets with `id` are updated. The user's card sets that are not listed in `currentCardSetIds` (plus newly inserted ids) are marked deleted. All changes happen in a single Mongo transaction.

**Auth**: required (session cookie + `X-Access-Token` + `X-Device-Id` + `X-Device-Type`).

**Input** (body):

```json
{
  "updatedCardSets": [ /* api.CardSet objects; a set without id must have creationId, same for its cards */ ],
  "currentCardSetIds": ["..."],
  "latestModificationDate": "2026-11-15T07:23:26Z"
}
```

`latestModificationDate` is optional: when present, the server checks that nothing was changed server-side after it.

**Output** (200):

```json
{
  "cardSetIds": { "<creationId>": "<new ObjectID hex>" },
  "cardIds": { "<card creationId>": "<new ObjectID hex>" },
  "latestModificationDate": "2026-11-15T07:23:26Z"
}
```

**Errors**: 400 (malformed body, invalid ids or arguments), 401, 409 (`data has been modified, pull is required`), 500.

### POST /api/cardsets/pull

**Description**: Returns the user's card sets modified after `latestModificationDate` plus the list of ids the client holds that no longer exist on the server (like a git pull).

**Auth**: required.

**Input** (body):

```json
{
  "currentCardSetIds": ["..."],
  "latestModificationDate": "2026-11-15T07:23:26Z"
}
```

Both fields are optional: `latestModificationDate` omitted means "pull everything".

**Output** (200):

```json
{
  "updatedCardSets": [ /* full api.CardSet objects */ ],
  "deletedCardSetIds": ["..."],
  "latestModificationDate": "2026-11-15T07:23:26Z"
}
```

**Errors**: 400 (empty or malformed body, invalid date), 401, 500.

### GET /api/cardsets/{id}

**Description**: Loads a public card set by id and returns a sanitized copy: progress is zeroed, card set and card ids are cleared, new random `creationId`s are generated, `userId` is cleared and `isAvailableInSearch` is set to false — the copy is ready to be added as the caller's own card set (no references to the original are kept, card progress lives inside a card).

**Auth**: optional.

**Input**: path parameter `id` — ObjectID hex.

**Output** (200):

```json
{ "cardSet": { /* api.CardSet */ } }
```

**Errors**: 400 (missing or invalid id), 500.

---

## service_cardsetsearch

Implements full-text search over public card sets. See [backend.md](backend.md) and [mongo_cardsetsearch.md](backend/mongo_cardsetsearch.md).

### GET /api/cardsets/search

**Description**: Searches public card sets with a Mongo text index (`name` with weight 3, `info.description` with weight 3, `terms` with weight 1). Words prefixed with `#` in the query (e.g. `#animals nature`) are matched against the card set tags case-insensitively; the rest of the query is a full-text search. At most 100 results are loaded, then they are clustered (max term-distance 3 within a cluster) and only the most relevant card set of each cluster is returned.

**Auth**: optional.

**Input**: query parameter `query` (required).

**Output** (200):

```json
{ "cardSets": [ /* short api.CardSet objects: id, name, tags, terms, userId, dates, info — no cards */ ] }
```

**Errors**: 400 (empty query), 500.

---

## service_dict

Stores word definitions and supports text search in them. See [backend.md](backend.md) and [mongo_dict.md](backend/mongo_dict.md).

### GET /api/dict/words/{term}

**Description**: Legacy (v1) endpoint. Returns the definitions of a single term from the v1 word collection.

**Auth**: optional.

**Input**: path parameter `term` (the term is lower-cased before lookup).

**Output** (200):

```json
{ "words": [ { "term": "...", "transcriptions": ["..."], "definitions": { "<PartOfSpeech>": [ { "definitions": ["..."], "examples": ["..."], "synonyms": ["..."], "antonyms": ["..."] } ] } } ] }
```

**Errors**: 500 (repository error).

### GET /api/v2/dict/words/{term}

**Description**: Same as the v1 endpoint but reads from the v2 word collection and returns structured definition pairs with labels.

**Auth**: optional.

**Input**: path parameter `term`.

**Output** (200): `{ "words": [ /* v2 Word objects, see [Common data types](#common-data-types), without audioFiles */ ] }`.

**Errors**: 500.

### GET /api/v3/dict/words

**Description**: Returns definitions for several terms at once, including audio files for pronunciation. This is the endpoint the Android app uses.

**Auth**: optional.

**Input**: query parameter `terms` — a comma-separated list of terms, e.g. `?terms=cat,dog`.

**Output** (200):

```json
{ "words": [ /* v2 Word objects including audioFiles: [{url, accent, transcription, text}] */ ] }
```

**Errors**: 400 (`no terms`), 500.

### GET /api/v2/dict/words/textsearch/{text}

**Description**: Finds dictionary words whose examples contain the given text (full-text search over the examples collection, limit 20) and returns only the definition entries with matched examples.

**Auth**: optional.

**Input**: path parameter `text` (lower-cased before the search).

**Output** (200): `{ "words": [ /* v2 Word objects with only matched defEntries */ ] }`.

**Errors**: 500.

### GET /api/v1/dict/files

**Description**: Returns a list of downloadable offline dictionary files (DSL dictionaries in gz archives) for the in-app offline dictionary feature.

**Auth**: none.

**Input**: none.

**Output** (200):

```json
{ "dicts": [ { "name": "...", "description": "...", "url": "...", "fromLang": "EN", "toLang": "EN", "size": 19854432, "modificationDate": "..." } ] }
```

**Errors**: 500.

---

## service_articles

Loads RSS feeds and stores articles. See [backend.md](backend.md) and [mongo_articles.md](backend/mongo_articles.md).

### GET /api/v1/headlines

**Description**: Returns the latest news headlines collected by the RSS crawler, sorted by date descending, up to 100, optionally filtered by category.

**Auth**: optional.

**Input**: query parameter `category` (optional): `all` or empty (no filter), `tech`, `news`, `science`.

**Output** (200):

```json
{ "headlines": [ { "id": "...", "sourceId": "...", "sourceName": "...", "sourceCategory": "tech", "title": "...", "description": "...", "link": "...", "date": "2026-11-15T07:23:26Z", "creator": "..." } ] }
```

**Errors**: 400 (invalid id), 500.

---

## service_dashboard

Provides the data for the first screen of the app. See [backend.md](backend.md).

### GET /api/v1/dashboard

**Description**: Returns the dashboard content: headline categories and a block of new card sets. The data is pulled via gRPC from the articles and cardsets services every 30 minutes and cached in memory.

**Auth**: none.

**Input**: none.

**Output** (200):

```json
{
  "headlineBlock": {
    "categories": [
      { "categoryName": "All|News|Tech|Science", "headlines": [ /* 15 headlines, same shape as /api/v1/headlines */ ] }
    ]
  },
  "newCardSetBlock": { "cardSets": [ /* short api.CardSet objects */ ] }
}
```

**Errors**: effectively none (always 200).

### GET /api/v2/dashboard

**Description**: Same as v1 plus a block of card sets grouped by popular tag. This is the endpoint the Android app uses.

**Auth**: none.

**Input**: none.

**Output** (200): the v1 fields plus:

```json
{
  "tagWithCardSetsBlock": {
    "tagWithCardSets": [ { "tag": { "name": "...", "count": 15 }, "cardSets": [ /* short api.CardSet objects */ ] } ]
  }
}
```

**Errors**: effectively none.

---

## Endpoint summary

| Method | Path | Service | Auth |
|---|---|---|---|
| POST | `/api/auth/social/{networkType}` | auth | none (creates a session) |
| POST/OPTIONS | `/api/auth/social/{networkType}/delete` | auth | none (CORS `*`) |
| POST | `/api/auth/refresh` | auth | session cookie + body tokens |
| POST | `/api/cardsets/push` | cardsets | required |
| POST | `/api/cardsets/pull` | cardsets | required |
| GET | `/api/cardsets/{id}` | cardsets | optional |
| GET | `/api/cardsets/search?query=` | cardsetsearch | optional |
| GET | `/api/dict/words/{term}` | dict | optional |
| GET | `/api/v2/dict/words/{term}` | dict | optional |
| GET | `/api/v3/dict/words?terms=` | dict | optional |
| GET | `/api/v2/dict/words/textsearch/{text}` | dict | optional |
| GET | `/api/v1/dict/files` | dict | none |
| GET | `/api/v1/headlines?category=` | articles | optional |
| GET | `/api/v1/dashboard` | dashboard | none |
| GET | `/api/v2/dashboard` | dashboard | none |
| GET | `/metrics` | all | none |
