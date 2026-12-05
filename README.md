# Fast Arceuus Library

A RuneLite plugin that shows **provably optimal book-collection routes** for the Arceuus Library
(Kourend). It minimises the long-run average time per delivered book.

RuneLite's built-in Kourend Library plugin works out where every book is and points at the requested
one. This plugin goes further: it treats the whole activity as a Markov decision process and solves it
exactly for the current layout. From your actual state (books held, the active request, where you are,
who you last helped) it shows which books to grab, in what order, and when a restocking lap pays off.

## How it works (short version)

1. **Find the layout.** The plugin points at the bookcase whose search narrows the 1,765 possible
   layouts down most for the walk (about 35 s from scratch on average), until one is left.
2. **Solve (~2 s, in the background).** It runs an exact Held-Karp route through every subset of the 15
   books plus average-cost policy iteration over 98,304 (customer, inventory) states.
3. **Guide.** It draws the route on the ground and numbers the bookcases. Re-planning happens instantly
   whenever your inventory or request changes.
4. **Inventory hints.** It boxes your reward books when you're on a long run (read them on the way, it
   costs no time) or need the space, and boxes the right energy potion when your run energy gets low.

Under the model, averaged over 24 sampled layouts:

| Strategy | Books/hour (Agility 99) | Books/hour (no railings) |
|---|---|---|
| Optimal (this plugin) | 177 | 165 |
| Collect every missing book when forced (perfect route order) | 168 | 157 |
| Grab books near the requested one | 131 | 117 |
| Fetch only the requested book | 111 | 100 |

The plugin's routes are 6-7% faster than the common "collect everything" strategy and about 75% faster
than fetching one book at a time. These figures assume 6 ticks of dialogue per book. See
[docs/analysis](docs/analysis/) for details.

## Documentation

See [docs/](docs/README.md): game-mechanics research, the optimisation model, design decisions,
compliance notes, and a logbook.

## Development

```bash
./gradlew test       # unit tests
./gradlew run        # launch RuneLite with the plugin (developer mode)
./gradlew analyze    # offline strategy comparison across layouts
./gradlew tool -Pmain=SearchGuideCompare -Pargs=7   # compare layout-search rules
```

## Licence

BSD 2-Clause. Includes data from RuneLite and the Shortest Path plugin. See
[THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
