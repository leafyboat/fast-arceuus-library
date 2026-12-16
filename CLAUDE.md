# CLAUDE.md

Notes for Claude working on this repo. The docs in `docs/`, a clone of the separate docs repository
(see Docs and git), are the source of truth; this file is the short version plus the rules that aren't
written down anywhere else.

## What this is

A RuneLite plugin (Plugin Hub style, Java 11, Lombok, JUnit 4) that shows optimal book-collection routes
for the Arceuus Library. It finds the layout, solves the library as a Markov decision process for that
layout, and draws the route, plus inventory hints (reward books to read, potion to drink). Start with
`README.md`, then `docs/README.md`.

## Hard rules

- **Jagex and RuneLite rules come first.** Read `docs/compliance.md` before adding anything that touches
  menus, input or game state. The plugin only reads what the client shows the player and draws
  overlays. Never add, remove, reorder or rename menu entries (no conditional menu swaps), never send
  input or automate anything, and make no network calls. If a feature is borderline, don't build it;
  explain the rule and offer an allowed alternative (e.g. RuneLite's own Menu Entry Swapper).
- **Plugin Hub.** Only `src/main` ships (`build=standard`), so code used only by tools and tests
  belongs in `src/test`. No `Thread.interrupt`, file I/O, reflection or own Gson/OkHttp in `src/main`;
  keep `LICENSE` as the Hub's text and the original headers on copied files. See `docs/release.md`.
- **Keep it lean.** Every changed line in this repository, tests and the README included, lands in the
  next Hub update's diff, and the Hub labels update PRs by its size so reviewers can triage (1.0.1: 24
  lines, `size-xs`; 1.0.2: 97 lines for a one-line code change, `size-s`). That's why the docs live in
  their own repository (D-021): write them as fully as they need. The review bot skips plugins whose
  shipped code passes 200k tokens, so `src/main` gets no dead code or speculative options. Make the
  smallest code change that works and say each thing
  once: the decision in `decisions.md`, a player note in the README, a one-line logbook entry. No
  comments that restate code, no tests for constants, and no rewording merged text just to tighten it.
  Check `git diff --stat <last tag>` before opening a PR.
- **Behaviour changes are deliberate (D-025).** `core/BehaviourTest` digests the solved policy, plans, paths and
  a guided search for fixed layouts and player states. A refactor or performance change must pass it
  untouched. If a change is meant to alter routes, update its expected lines and say in the PR what
  changed and why. Plugin glue gets mocked-client tests in RuneLite's own style (`PluginLifecycleTest`),
  not manual in-game checks; check in game only for game facts a mock can't know.
- **Never operate the game yourself.** No computer-use or screen tools on RuneScape. For in-game checks,
  start `./gradlew run` in the background with its output going to the session scratchpad, tell the
  user what to do in game, and wait for them to say they're done (or for the client to exit).
- **Privacy.** Client logs contain the player's in-game name (dialogue lines, chat). Never commit logs,
  never copy log lines into the repo, and never print names in tool output or docs: aggregates only.
  `TimingLogPlugin` (developer-only, in `src/test`) swaps the player's name for "Player"; keep it that way.
- **Measurements, not anecdotes.** Numbers in the README and docs come from the model or from
  repeatable measurements (`core/Timing`, `docs/analysis`). Don't quote the user's informal play
  sessions as performance evidence.

## Commands

```bash
./gradlew test                                   # unit tests (all must pass before committing)
./gradlew run                                    # RuneLite with the plugin, --developer-mode --debug
./gradlew run -Ptiming                           # ...plus TimingLogPlugin, for timing measurements
./gradlew analyze -Pargs="--layouts 24 --agility 99 --threads 8 --out docs/analysis/agility-99.md"
./gradlew tool -Pmain=<Class> -Pargs="..."       # any tool in src/test/java/.../tools
```

Tools worth knowing (`src/test/java/com/fastarceuuslibrary/tools/`):

- `StrategyAnalysis` (via `analyze`): strategy reports in `docs/analysis/`. Rerun at Agility 99 and 1
  whenever timings or the model change, then `StrategyChart` and `XpChart` to redraw the README charts
  (light and dark SVGs in `docs/images/`) and update the README tables from their output.
- `AutopilotCompare 24`: the Library Autopilot comparison in `docs/research/library-autopilot.md`.
- `SearchGuideCompare 7`: layout-search rules (D-014).
- `TimingSensitivity`: books/hour under different timing assumptions.
- `StateFactors --out docs/analysis/state-factors.md`: which player-state factors (session length,
  Agility, walking or out of energy, search speed) change the decisions and not just the speed (D-018).
- `TickTimings <log>`: action timings from a debug session log (`FAL timing` lines from `TimingLogPlugin`, so play with `./gradlew run -Ptiming`).
- `PlaylogCheck <log> <layout> <start> <end> <agility>`: a session against the model for the same requests.

Solves take a couple of seconds per layout; run long tools in the background. Don't run two Gradle
builds at once.

## Model conventions

- Time is in **half-ticks** (running = 1 per tile). Every run is rounded up to whole ticks where it
  reaches a transport or a stop (`NavGraph.wholeTicks`), because the player moves once per tick.
- Action times are tick-perfect and measured (`core/Timing`, D-017): search 3, stairs 2, railing jump 6
  (+2 from the top floor), dialogue 3 per book. Config defaults read these constants; tools must too,
  never hard-coded numbers.
- The books/hour shown is a **ceiling** (tick-perfect play). Dialogue is a constant per book, so it only
  changes the books/hour, never the policy.
- `core/` is pure Java with no RuneLite types and is unit-tested headlessly; RuneLite glue lives in the
  plugin package. See `docs/design/architecture.md` and `docs/design/optimization-model.md`.

## Game and API facts that have bitten us

- A held book still shows when its bookcase is searched ("You already have a copy"); only Varlamore
  Envoy's bookcase can legitimately look empty (D-015).
- Customers' talk option is **Help**, not Talk-to. Dialogue chat messages are `Speaker|text`
  (`ChatMessageType.DIALOG`); player names come with non-breaking spaces (`Text.sanitize`).
- RuneLite stamps a click with the tick that follows it: a click logged at tick t can move the player
  on tick t.
- Reading a Book of Arcane Knowledge as you arrive at a bookcase delays the search until reading stops.
- RuneLite API 1.13.9: use `net.runelite.api.gameval` ids; `WidgetItem` has no `getIndex()` (use
  `getWidget().getIndex()` for the inventory slot).
- Book of Arcane Knowledge: 15 × Magic level or 5 × Runecraft level per book (OSRS Wiki).

## UI conventions

- Highlights and labels stay on for a whole phase and never blink tick to tick. The reward-book
  outline is off during back-to-back turn-ins, on from the moment the route includes a bookcase search,
  off at the next customer dialogue. A clear, steady cue beats saving a few ticks.
- Charts follow the dataviz rules: validated palette, light and dark versions, values labelled or
  tabled next to the chart.

## Docs and git

- Record design choices as numbered decisions in `docs/decisions.md` (D-001 onwards, in sequence), game facts with
  their source in `docs/research/game-mechanics.md`, and dated progress in `docs/logbook.md`.
  Update the README in the same commit as the change it describes, and push the matching docs commit
  with it.
- `docs/` is its own repository,
  [leafyboat/fast-arceuus-library-docs](https://github.com/leafyboat/fast-arceuus-library-docs), which
  this repository ignores (D-021). If it's missing, run
  `git clone https://github.com/leafyboat/fast-arceuus-library-docs.git docs`, and pull it before
  starting work. Commit and push docs changes straight to its `main` (`git -C docs ...`).
- Docs are plain, concise prose in British spelling (optimise, licence), with no time estimates.
- Changes that touch only the README or CLAUDE.md can be pushed straight to `main`. Every
  other change goes through a pull request: commit on a branch, push it and open a PR into `main`
  once tests pass. The owner reviews and merges. Never push code to `main` directly, even though the
  owner's credentials can bypass the pull-request rule. Never commit secrets, logs or `build/`.
- GitHub rulesets protect the public repo: `main` can't be force-pushed or deleted, and `v*` tags can't
  be moved or deleted, because Plugin Hub builds pin a commit. Never rewrite pushed history; fix forward
  with a new commit and a new tag. Pull requests are required for anyone but the owner.
