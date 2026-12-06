# service_articles: Mongo Collections

[← backend.md](../backend.md) · [api.md](../api.md)

service_articles owns the `headlines` database.

## headlines.headlines

News headlines collected by the RSS/Atom crawler. At most 5000 headlines are kept per source.

| Field | Type | Meaning |
|---|---|---|
| `_id` | ObjectID | generated on insert |
| `sourceId` | string | `headline_sources._id` hex |
| `sourceName` | string | e.g. "The Verge" |
| `sourceCategory` | string | `news`, `tech` or `science` |
| `title` | string | |
| `description` | string | optional |
| `link` | string | article URL, the deduplication key |
| `date` | DateTime | publication date |
| `creator` | string | author, nullable |

### Indexes

| Name | Key | Purpose |
|---|---|---|
| `date_index` | `{date: -1}` | latest headlines queries |
| `sourceCategory_index` | `{sourceCategory: -1}` | category filter |

## headlines.headline_sources

The list of feeds the crawler polls. Seeded at startup (The Guardian, NBC News, CNN, ABC News, CBS News, Hacker News, TechCrunch, The Verge, Engadget, Wired, Scientific American, Science News, ScienceBlogs, CoRecursive).

| Field | Type | Meaning |
|---|---|---|
| `_id` | ObjectID | generated on insert |
| `intId` | int | stable seed id used for upserts |
| `title` | string | |
| `description` | string | |
| `type` | string | `rss` or `atom` |
| `link` | string | feed URL |
| `nextCrawlDate` | DateTime | updated after each crawl |
| `crawlPeriod` | int64 | nanoseconds (60 minutes) |
| `category` | string | `news`, `tech` or `science` |

### Indexes

| Name | Key | Purpose |
|---|---|---|
| `nextCrawlDate_index` | `{nextCrawlDate: -1}` | finding sources ready to crawl |
