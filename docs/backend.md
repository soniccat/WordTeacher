# Backend

The backend is written in Go and split into microservices. It is completely self-hosted: there are no third-party API dependencies, and anyone can run the whole solution on their own machine with Docker Compose.

See also: [api.md](api.md) — the public HTTP API contracts of every microservice.

## Project structure

Root: [backend](../backend)

| Folder | Purpose |
|---|---|
| `service_auth` | Authorization and account management |
| `service_cardsets` | Card set synchronization |
| `service_cardsetsearch` | Search over shared card sets |
| `service_articles` | RSS loading and storing articles |
| `service_dashboard` | Data for the first screen of the app |
| `service_dict` | Word definitions and text search in them |
| `api/` | Shared module with public JSON DTOs (`CardSet`, `Card`, dictionary word models) |
| `models/` | Shared module with user/token domain models and the session validator |
| `tools/` | Shared module: Mongo wrapper (central db/collection names), logger, config, response writers, session manager |
| `config/` | nginx API gateway config, Prometheus/Loki/Alloy configs |
| `scripts/` | Standalone tools: phrase exporter, wordlist filter/converter, ipset filler |
| `cron/`, `mongo_backup/` | Host crontab (TLS renewal, Mongo backups) and backup scripts |
| `grafana_jsons/` | Exported Grafana dashboards |
| `docker-compose.yml`, `Makefile`, `*.Dockerfile` | How everything is built and run |

Each microservice has the same layout: `cmd/app` (main, application wiring, routes) and `internal/` (routing/handlers, storage, model, workers). Services with a gRPC API also keep the `.proto` and generated code in `pkg/grpc`.

## Running

To start all the services locally: `make up` from the `backend` directory (uses `prod.env`; `make uptest` runs the test environment with `-test` suffixed ports and volumes). The Makefile also has per-service targets (`make authup`, `make dictbuild`, …), test targets (`make runtests` — integration tests against the test Mongo) and cron setup targets.

## Infrastructure (docker-compose)

| Component | Purpose |
|---|---|
| nginx | API gateway: routes `/api/*` to the services, serves static files (dictionaries, audio, docs) and proxies internal gRPC |
| MongoDB 5 (replica set) | Persistent storage; databases: `users`, `cardSets`, `cardSetSearch`, `wiktionary`, `headlines` (see below) |
| Redis | User sessions (via [scs](https://github.com/alexedwards/scs), 8-day lifetime) |
| Prometheus, Grafana, Loki, Alloy, exporters | Monitoring and log collection; every service exposes `GET /metrics` |

## Microservices

### service_auth — authorization and account management

Handles client sign-in: exchanges a social-network token (Google, VK ID, Yandex ID, Telegram) for a pair of Word Teacher access (1h) and refresh (3 days) tokens, creates users, stores the tokens and refreshes them. Sessions live in Redis.

Every request passes the `session` cookie; the card set sync endpoints additionally require the `X-Access-Token` header (see [api.md](api.md#general-conventions)).

Only the user's network ids are stored (no emails or names). The endpoint `/api/auth/social/{networkType}/delete` backs the [web account deletion page](frontend.md).

* HTTP: `POST /api/auth/social/{networkType}`, `POST /api/auth/social/{networkType}/delete`, `POST /api/auth/refresh` — [api.md](api.md#service_auth)
* Mongo: `users` database — [mongo_auth.md](backend/mongo_auth.md)

### service_cardsets — card set synchronization

The authoritative storage of users' card sets. Provides the git-like sync API: push (write local changes, mark missing sets deleted, deduplicate by `creationId`) and pull (delta by modification date, with deleted ids). Also serves public card sets over gRPC (for search and dashboard) and `GET /api/cardsets/{id}` which returns a sanitized copy of a public set — progress zeroed, ids cleared — ready to be added as the caller's own set. A per-user mutex and a Mongo transaction guard concurrent pushes.

* HTTP: `POST /api/cardsets/push`, `POST /api/cardsets/pull`, `GET /api/cardsets/{id}` — [api.md](api.md#service_cardsets)
* gRPC: `cardsetsgrpc.CardSets` (`GetCardSets` stream, `GetCardSetById`, `GetCardSetTags`)
* Mongo: `cardSets` database — [mongo_cardsets.md](backend/mongo_cardsets.md)

### service_cardsetsearch — search in card sets

Full-text search over public card sets. Maintains its own denormalized copy of the card sets: a background worker pulls modified card sets from service_cardsets via gRPC every 30 minutes and upserts the ones marked available in search. The search uses a Mongo text index over the name, description and terms, supports `#tag` queries, and clusters the results so that near-duplicate sets don't flood the output.

* HTTP: `GET /api/cardsets/search` — [api.md](api.md#service_cardsetsearch)
* Mongo: `cardSetSearch` database — [mongo_cardsetsearch.md](backend/mongo_cardsetsearch.md)

### service_articles — RSS articles

Periodically crawls RSS/Atom feeds (The Guardian, CNN, Hacker News, TechCrunch, The Verge, Wired, Scientific American and others; the sources are seeded at startup) and stores the headlines. Trimming keeps at most 5000 headlines per source.

* HTTP: `GET /api/v1/headlines` — [api.md](api.md#service_articles)
* gRPC: `articlesgrpc.Headlines` (`GetHeadlines` stream, used by the dashboard)
* Mongo: `headlines` database — [mongo_articles.md](backend/mongo_articles.md)

### service_dashboard — first screen data

A composition service: pulls headlines (15 per category) and the newest public card sets (15 total + 15 per tag) from the other microservices via gRPC, caches everything **in memory** (no Mongo) and refreshes the cache every 30 minutes. Serves the data for the Home screen of the app.

* HTTP: `GET /api/v1/dashboard`, `GET /api/v2/dashboard` — [api.md](api.md#service_dashboard)

### service_dict — word definitions

Serves English word definitions parsed from [Wiktionary](https://www.wiktionary.org) (the dump is parsed by [go-wiktionary-parse](https://github.com/soniccat/go-wiktionary-parse) and loaded into Mongo by an external ETL — the service itself is read-only). Word examples are stored in a separate collection with a text index, which powers the "find words used in examples" search. Also lists the downloadable offline dictionaries (DSL files) served as static files by nginx.

* HTTP: `GET /api/dict/words/{term}` (v1), `GET /api/v2/dict/words/{term}`, `GET /api/v3/dict/words?terms=`, `GET /api/v2/dict/words/textsearch/{text}`, `GET /api/v1/dict/files` — [api.md](api.md#service_dict)
* Mongo: `wiktionary` database — [mongo_dict.md](backend/mongo_dict.md)

## Data storage

Each microservice working with Mongo has a separate document describing its collections:

| Microservice | Database | Document |
|---|---|---|
| service_auth | `users` | [mongo_auth.md](backend/mongo_auth.md) |
| service_cardsets | `cardSets` | [mongo_cardsets.md](backend/mongo_cardsets.md) |
| service_cardsetsearch | `cardSetSearch` | [mongo_cardsetsearch.md](backend/mongo_cardsetsearch.md) |
| service_articles | `headlines` | [mongo_articles.md](backend/mongo_articles.md) |
| service_dict | `wiktionary` | [mongo_dict.md](backend/mongo_dict.md) |

service_dashboard keeps its data in memory only. Redis holds user sessions only. Collections are created lazily by the services; indexes are ensured at startup.

Daily backups (cron): all databases except `wiktionary` are dumped from the local Mongo (and uploaded to FTP); the `wiktionary` database is dumped from a separate host.

## Cross-service interaction

```
Android app ──HTTP──▶ nginx (9090) ──▶ auth / cardsets / cardsetsearch / dict / articles / dashboard

cardsetsearch ──gRPC──▶ cardsets
dashboard    ──gRPC──▶ cardsets, articles

all services (except dashboard) ──▶ Mongo
auth, cardsets, cardsetsearch, dict, dashboard ──▶ Redis (sessions)
```
