# service_dict: Mongo Collections

[← backend.md](../backend.md) · [api.md](../api.md)

service_dict reads the `wiktionary` database. The data is written by an external ETL: the [Wiktionary](https://www.wiktionary.org) dump is parsed with [go-wiktionary-parse](https://github.com/soniccat/go-wiktionary-parse) and loaded into these collections (the service itself never writes).

## wiktionary.words (v1, legacy)

Used by the v1 word endpoint.

| Field | Type | Meaning |
|---|---|---|
| `term` | string | |
| `transcriptions` | array of strings | |
| `etymology` | int | etymology index |
| `definitions` | map | key: part-of-speech string (e.g. "noun"); value: array of `{def, examples, synonyms, antonyms}` |
| `order` | number | present in documents, used for sorting |

### Indexes

| Name | Key |
|---|---|
| `term_index` | `{term: -1}` |

## wiktionary.words2 (v2)

The current, structured word storage used by the v2/v3 endpoints.

| Field | Type | Meaning |
|---|---|---|
| `term` | string | original-case term |
| `term_lowercased` | string | the lookup key |
| `transcriptions` | array of strings | |
| `audios` | array | `{fileName, accent?, transcription?, text?}` — files are hosted as static files by nginx |
| `etymology` | int | |
| `defs` | array | definitions grouped by part of speech, see below |
| `defs[].partofspeech` | string | e.g. "noun" |
| `defs[].defentries` | array | `{def: {value, labels[]}, examples[], synonyms[], antonyms[]}` |

### Indexes

| Name | Key | Purpose |
|---|---|---|
| `term_lowercased_index` | `{term_lowercased: -1}` | term lookups |

## wiktionary.words2examples

One document per example sentence of a word — split out from `words2` so a Mongo text index can search over the examples (this powers `GET /api/v2/dict/words/textsearch/{text}`).

| Field | Type | Meaning |
|---|---|---|
| `wordId` | ObjectID | reference to `words2._id` (used in the aggregation `$lookup`) |
| `example` | string | the example sentence |
| `defPairIndex` | int | index into `words2.defs[]` |
| `defEntryIndex` | int | index into `defs[].defentries[]` |
| `exampleIndex` | int | index into `defentries[].examples[]` |

### Indexes

| Name | Key | Purpose |
|---|---|---|
| `search_index` | text index on `example` (weight 1) | example full-text search |
