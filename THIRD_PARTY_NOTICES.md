# Third-party notices

## RuneLite: Kourend Library plugin

`src/main/java/com/fastarceuuslibrary/core/LibraryData.java` contains the bookcase coordinates and
the five book sequences from RuneLite's `kourendlibrary` plugin (`Library.java`).

> Copyright (c) 2018 Abex. All rights reserved. Licensed under the BSD 2-Clause License
> (https://github.com/runelite/runelite/blob/master/LICENSE).

## Shortest Path plugin (Skretzo/shortest-path)

- `src/main/resources/com/fastarceuuslibrary/collision_25_59.bin` is region `25_59` taken unmodified
  from `collision-map.zip`.
- The `RAILING` rows of `src/main/resources/com/fastarceuuslibrary/transports.tsv` come from
  `transports/agility_shortcuts.tsv`.

> Copyright (c) Skretzo and contributors. Licensed under the BSD 2-Clause License
> (https://github.com/Skretzo/shortest-path/blob/master/LICENSE).

## Staircase data

The `STAIRS` rows of `transports.tsv` are game facts: where each staircase can be clicked from and
where it puts you. They were cross-checked against two sources:

- crowdsourced player movements in [mejrs/data_osrs](https://github.com/mejrs/data_osrs)
  (`transports_osrs.json`, `locations/2785x.json`), which declares no licence;
- the Shortest Path plugin's `transports.tsv` (BSD 2-Clause) for the wing staircases.
