# Project Structure:

## Android:
The app is built with [Kotlin Multiplatform](https://kotlinlang.org/docs/multiplatform.html) to share most of the logic between platforms. Two modules:

| Module | Purpose |
|---|---|
| [shared](../shared) | All the business logic and UI: features (ViewModels), repositories, workers, services, Compose screens |
| [android_app](../android_app) | The Android application: entry points, platform implementations, Android-only features (learning screens), build flavors |

The `shared` module has two active source sets (a desktop target exists in the code but is not currently supported):

| Source set | Contains |
|---|---|
| `shared/src/commonMain` | Platform-independent code: features, repositories, workers, models, service APIs |
| `shared/src/composeSharedMain` | Compose Multiplatform UI and the shared Dagger DI graph (used by Android and desktop) |
| `shared/src/androidMain` | Android implementations of platform interfaces: NLP, HTML parsing, audio, analytics, database drivers |

For more details read [android.md](./docs/android.md)

## Backend:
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

For more details read [backend.md](./docs/backend.md)

# Frontend
The web frontend lives in [deletionPage](../deletionPage). It is a single web page that lets users request deletion of their Word Teacher account — a page Google Play requires every app with account creation to provide on the web, so users can delete their account even without the app installed.

For more details read [frontend.md](./docs/frontend.md)

# References
If more details are required, read corresponding doc:

| Topic                     | Doc to read                            |
|---------------------------|----------------------------------------|
| api constract             | [api.md](./docs/api.md)                |
| android app features      | [features](./docs/features.md)         |
| android data layer        | [repositories](./docs/repositories.md) |
| android sqlite structure  | [database](./docs/database.md)         |
| android backgound workers | [workers](./docs/workers.md)           |
| backend mongo structure   | per microserivce in ./docs/backend     |
| skills                    | [skills](./docs/skills.md)             |

# git

Stage new files or modified files automatically
