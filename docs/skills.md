# AI Skills

The repository ships a set of AI agent skills in [.opencode/skills](../.opencode/skills). They are used together with the [OpenCode](https://opencode.ai) coding agent to automate repetitive development tasks: the agent loads a skill's instructions and follows them step by step.

## create-hint-view

[Source](../.opencode/skills/create-hint-view/SKILL.md)

Adds a new dismissible and persistent hint to any app screen using the shared Compose `HintView` component, or replaces an existing static instruction text with `HintView`. A hint:

* is registered as a new `HintType` in `SettingStore+Hints.kt` (persisted by ordinal — the values must never be reordered),
* has its text defined in `HintType+toAttributedString.kt`,
* is wired to the screen's ViewModel (`needShow<Hint>Hint` state + `onHintHidden()`),
* is inserted into the composable and shown until the user dismisses it.

Use it when asked to "add a hint with HintView", "replace a text with HintView" or "register a new HintType".

## wordlist-topics

[Source](../.opencode/skills/wordlist-topics/SKILL.md)

Splits a wordlist file (one word or phrase per line) into topical dictionary groups (`topic_*.wordlist`, e.g. animals, food, science) plus alphabetical `general_*` buckets, each about 150–400 KB. Optionally excludes entries already used in other built wordlists. Guarantees every entry lands in exactly one output file.

The classification is keyword-based (Python scripts in the skill's `scripts/` folder): `generate_topics.py` runs the classification, dry-run validation and writes the output; `topic_keywords.py` and `build_groups_local.py` hold the keyword sets.

Use it when a large wordlist needs to be turned into topic-based dictionaries users can choose from (e.g. building the downloadable dictionaries served by the dict microservice).
