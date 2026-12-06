# service_cardsetsearch: Mongo Collections

[← backend.md](../backend.md) · [api.md](../api.md)

service_cardsetsearch owns the `cardSetSearch` database.

## cardSetSearch.cardSets

A denormalized, search-optimized copy of the public card sets. It's filled by the service's background worker: every 30 minutes it pulls card sets modified since the last known date from service_cardsets via gRPC and upserts the ones with `isAvailableInSearch == true` (the upsert key is `cardSetId`). Cards are not copied — only the terms, which is all the search needs.

| Field | Type | Meaning |
|---|---|---|
| `_id` | ObjectID | local document id |
| `cardSetId` | ObjectID | the source `cardSets.cardSets._id`; returned to clients as the card set `id` |
| `name` | string | |
| `tags` | array of strings | lowercased tags |
| `userId` | ObjectID | |
| `creationDate` / `modificationDate` | DateTime | |
| `terms` | array of strings | sorted card terms, used for result clustering |
| `info` | sub-document | `{Description: string, Source: string|null}` — note the capitalized field names as stored |

### Indexes

| Name | Key | Purpose |
|---|---|---|
| `search_index` | text index: `name` (weight 3), `info.description` (weight 3), `terms` (weight 1) | full-text search |
| `tags_index` | `{tags: -1}` | `#tag` queries |
