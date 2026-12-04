# Fast Arceuus Library

A RuneLite plugin that shows **provably optimal book-collection routes** for the Arceuus Library
(Kourend). It minimises the long-run average time per delivered book.

RuneLite's built-in Kourend Library plugin works out where every book is and points at the requested
one. This plugin goes further: it treats the whole activity as a Markov decision process and solves it
exactly for the current layout. From your actual state (books held, the active request, where you are,
who you last helped) it shows which books to grab, in what order, and when a restocking lap pays off.

## How it works (short version)

1. **Find the layout.** Search a few bookcases. The plugin narrows 1,765 possible layouts down to one.
2. **Solve (~2 s, in the background).** It runs an exact Held-Karp route through every subset of the 15
   books plus average-cost policy iteration over 98,304 (customer, inventory) states.
3. **Guide.** It draws the route on the ground and numbers the bookcases. Re-planning happens instantly
   whenever your inventory or request changes.

Under the model, the optimal policy is about 7% faster than the common "collect every missing book when
forced" strategy (even with a perfect route order), and about 70% faster than fetching only the requested book.
See [docs/analysis](docs/analysis/) for details.

## Documentation

See [docs/](docs/README.md): game-mechanics research, the optimisation model, design decisions,
compliance notes, and a logbook.

## Development

```bash
./gradlew test       # unit tests
./gradlew run        # launch RuneLite with the plugin (developer mode)
./gradlew analyze    # offline strategy comparison across layouts
```

## Licence

BSD 2-Clause. Includes data from RuneLite and the Shortest Path plugin. See
[THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
