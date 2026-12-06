# Workers

Workers run the app's background work: serialized database access, sync with the backend and heavy computations. They live in [shared/src/commonMain/.../workers](../shared/src/commonMain/kotlin/com/aglushkov/wordteacher/shared/workers). See also [repositories.md](repositories.md) and [database.md](database.md).

| Worker | What it does |
|---|---|
| `DatabaseWorker` | Serializes **all** writes to the main database through a single queue (on `Dispatchers.IO`). Supports id-keyed cancellable *debounced* tasks: re-sending with the same id replaces the pending task and resets its 400 ms timer — this is how card editing is saved without flooding the DB |
| `SerialQueue` | The coroutine serial executor used by the workers above: tasks are executed one at a time; delayed tasks with the same id replace each other |
| `DatabaseCardWorker` | The card-state machine: guarantees that card write operations don't intersect. States (kept as a stack): SYNCING, EDITING, UPDATING_SPANS, UPDATING_FREQUENCY — a state pauses the workers it conflicts with and resumes them after. All card/card set updates from the UI and from learning go through it |
| `CardSetSyncWorker` | Git-like sync of your card sets with the Space backend. On sign-in it pulls; local changes (observed from the DB with a 1 s debounce) trigger a push; on a conflict (HTTP 409) it switches back to pulling. Merge rule: the newest modification date wins; deleted sets are propagated in both directions. Retries with backoff (pull 5 s, push 20 s) |
| `SpanUpdateWorker` | Computes where a card's term appears inside its definitions and examples (using a cloned, thread-safe NLPCore) so the term can be hidden in learning exercises. Processes only cards with `needToUpdate*Spans` flags set; pauses while the user edits or learns |
| `CardFrequencyUpdateWorker` | Fills the word-frequency value for cards where it is undefined (in chunks of 20) — frequent words are learned first, so this worker feeds the learning order |
| `FillMisspellingDBController` (interface) | Fills the misspelling database on first launch: iterates the wordlist, computes SymSpell delete-variant hashes and upserts them in batches; resumable via a persisted offset. On Android it's implemented with WorkManager (`FillMisspellingDBWorker`) so the work survives process death, with a progress notification |

## Startup tasks

On launch `GApp` runs an ordered queue of tasks: `CopyDictTask` (copy the bundled `words.wordlist` when its version changes), `LoadNLPCoreTask` (load the OpenNLP models), `AddArticleSampleTask` and `AddCardSetSampleTask` (first-launch samples).
