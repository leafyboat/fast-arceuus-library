# Fast Arceuus Library

A RuneLite plugin that shows book-collection routes for the Arceuus Library (Kourend) that minimise
the long-run average time per delivered book.

RuneLite's built-in Kourend Library plugin works out where every book is and points at the requested
one. This plugin builds on the same layout data and plans the whole trip: it treats the activity as a
Markov decision process and solves it for the current layout. From your actual state (books held, the
active request, where you are, who you last helped) it shows which books to grab, in what order, and
when a restocking lap pays off. The routes are optimal under the plugin's model of the library (see
[the model](https://github.com/leafyboat/fast-arceuus-library-docs/blob/main/design/optimization-model.md) and its known limits in [decisions](https://github.com/leafyboat/fast-arceuus-library-docs/blob/main/decisions.md)).

Everything is drawn as overlays from what the client already shows you. The plugin adds no menu
options, sends no input and makes no network requests.

**Kourend Library is switched off while this plugin is on.** The two draw on the same bookcases and
customers, so RuneLite turns its built-in Kourend Library plugin off when this one starts, and turns
this one off if you switch Kourend Library back on. You lose its sidebar list of book locations
(turn on *Label all books* to see every book in the game world) and its Varlamore Envoy marker for
The Depths of Despair: switch back to Kourend Library for that quest. Uninstalling this plugin leaves
Kourend Library off until you switch it back on in the plugin list.

## How it works (short version)

1. **Find the layout.** The plugin points at the bookcase whose search narrows the 1,765 possible
   layouts down most for the walk (about 47 s from scratch on average), until one is left.
2. **Solve (about 3 s, in the background).** It runs an exact Held-Karp route through every subset of the 15
   books plus average-cost policy iteration over 98,304 (customer, inventory) states.
3. **Guide.** It draws the route on the ground and numbers the bookcases. Re-planning happens instantly
   whenever your inventory or request changes.
4. **Inventory hints.** It boxes your reward books when you're on a long run (read them on the way, it
   costs no time) or need the space, and boxes the right energy potion when your run energy gets low.

## Performance

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="https://raw.githubusercontent.com/leafyboat/fast-arceuus-library-docs/main/images/strategies-dark.svg">
  <img alt="Books per hour by strategy, tick-perfect play, Agility 99: this plugin 182, collect every missing book when forced 172, grab books near the requested one 131, fetch only the requested book 110." src="https://raw.githubusercontent.com/leafyboat/fast-arceuus-library-docs/main/images/strategies-light.svg" width="760">
</picture>

The books/hour the plugin shows is a **ceiling**: the long-run rate of the optimal route for your
layout if you play tick-perfectly, so that every click lands on the tick the last action's result
shows. The action times behind it were measured in game with a tick-stamped debug log (a developer
tool in this repo, not part of the plugin):

| Action | Tick-perfect time |
|---|---|
| Search a bookcase | 3 ticks |
| Climb stairs | 2 ticks |
| Railing jump from the middle floor (Agility 52) / the top floor (Agility 62) | 6 / 8 ticks |
| Talking to customers, per book | 3 ticks (a tick per dialogue line) |

Running covers 2 tiles per tick, and a run always ends on a whole tick. Every strategy below uses the
same times, averaged over 24 layouts sampled from all 1,765:

| Strategy | Books/hour (Agility 99) | Books/hour (no railings) |
|---|---|---|
| Optimal (this plugin) | 182 | 172 |
| Collect every missing book when forced (perfect route order) | 172 | 163 |
| Grab books near the requested one | 131 | 119 |
| Fetch only the requested book | 110 | 101 |

Searching and talking cost every strategy the same 6 ticks per book, so the differences are all
walking. The optimal rate depends on the layout: across all 1,765 layouts it runs from 171 to 202
books/hour at Agility 99, and 8 in 10 layouts fall between 177 and 192.

Hopping worlds for a better layout pays only below about 180 books/hour, the slowest third of
layouts. Finding the new layout costs about 47 s of searching, and the gain lasts only until your old
layout would have reshuffled. From the slowest layouts, hopping right after a reshuffle gains up to
about 16 books over the next 90 minutes.

The ceiling assumes you can always run, which takes energy potions. Without them a full energy bar
lasts about 14 books, and after that the rate drops to about 147 books/hour (153 in full graceful).
The best route barely changes either way. The plan also assumes you keep playing; knowing exactly
when you'll stop would gain about 1.5 books per session
([details](https://github.com/leafyboat/fast-arceuus-library-docs/blob/main/analysis/state-factors.md)).

### Experience per hour

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="https://raw.githubusercontent.com/leafyboat/fast-arceuus-library-docs/main/images/xp-dark.svg">
  <img alt="Experience per hour by level at 182 books per hour: Magic rises from 2,730 at level 1 to 270,270 at 99; Runecraft from 910 to 90,090." src="https://raw.githubusercontent.com/leafyboat/fast-arceuus-library-docs/main/images/xp-light.svg" width="760">
</picture>

Each delivered book gives a Book of Arcane Knowledge, which you read for 15 × your Magic level or
5 × your Runecraft level in experience (OSRS Wiki). The plugin highlights the books to read while you
run between bookcases, where reading costs no time. At the ceiling of 182 books/hour:

| Level | Magic XP/hour | Runecraft XP/hour |
|---|---|---|
| 50 | 136,500 | 45,500 |
| 60 | 163,800 | 54,600 |
| 70 | 191,100 | 63,700 |
| 80 | 218,400 | 72,800 |
| 90 | 245,700 | 81,900 |
| 99 | 270,270 | 90,090 |

Without the railing jumps (Agility below 52) the ceiling is 172 books/hour, about 5% less.

See [the analysis reports](https://github.com/leafyboat/fast-arceuus-library-docs/tree/main/analysis) and [D-017](https://github.com/leafyboat/fast-arceuus-library-docs/blob/main/decisions.md) for the method.

## Documentation

See the [docs repository](https://github.com/leafyboat/fast-arceuus-library-docs): game-mechanics
research, the optimisation model, design decisions, compliance notes, and a logbook.

## Development

Only `src/main` is built into the plugin. The tests and the research tools in
`src/test/java/.../tools` stay in this repository. The tools read and write the docs, so clone the docs
repository into `docs/` first (this repository ignores it).

```bash
git clone https://github.com/leafyboat/fast-arceuus-library-docs.git docs
./gradlew test       # unit tests
./gradlew run        # launch RuneLite with the plugin (developer mode)
./gradlew run -Ptiming   # ...plus the developer timing log, for TickTimings
./gradlew analyze    # offline strategy comparison across layouts
./gradlew tool -Pmain=SearchGuideCompare -Pargs=7   # compare layout-search rules
./gradlew tool -Pmain=TickTimings -Pargs="runelite.log"   # action timings from a debug session log
./gradlew tool -Pmain=StrategyChart                  # redraw the README charts from docs/analysis
./gradlew tool -Pmain=XpChart                        #   (and the experience chart and table)
```

## Thanks

- **RuneLite's Kourend Library plugin** (Abex): the bookcase coordinates, the five book sequences, the
  book list, and how a bookcase search is detected. Layout tracking here works on the same model.
- **[Shortest Path](https://github.com/Skretzo/shortest-path)** (Skretzo and contributors): the
  library's collision map and the railing shortcuts.
- **[mejrs/data_osrs](https://github.com/mejrs/data_osrs)**: crowdsourced player movements, the
  source of the staircase data.
- **Library Autopilot**: two ideas, pointing at the next bookcase to search while the layout is still
  unknown, and highlighting reward books when the inventory fills up. No code was taken from it.
- **The [OSRS Wiki](https://oldschool.runescape.wiki/)** for game facts.

## Licence

BSD 2-Clause. Includes code and data from RuneLite and the Shortest Path plugin, and data from
mejrs/data_osrs. See [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
