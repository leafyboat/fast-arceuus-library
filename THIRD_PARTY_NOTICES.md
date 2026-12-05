# Third-party notices

This plugin reuses data and code from the projects below. Thank you to their authors.

## RuneLite: Kourend Library plugin

Source: [runelite/runelite](https://github.com/runelite/runelite), `runelite-client/.../plugins/kourendlibrary`.

- `core/LibraryData.java`: the 353 bookcase coordinates and the five book sequences, from `Library.java`.
- `core/Book.java`: the list of library books with their item ids and titles, from `Book.java`.
- `FastArceuusLibraryPlugin`: the way a bookcase search is detected (the clicked bookshelf, the search
  animation, then the item box or the "nothing useful" message) follows `KourendLibraryPlugin.java`.

Both copied files keep the original licence header:

```
Copyright (c) 2018 Abex
All rights reserved.
```

Licensed under the BSD 2-Clause License (text below).

## Shortest Path plugin

Source: [Skretzo/shortest-path](https://github.com/Skretzo/shortest-path), by Skretzo and contributors.

- `collision_25_59.bin` is region `25_59` of `collision-map.zip`, unmodified.
- The `RAILING` rows of `transports.tsv` come from `transports/agility_shortcuts.tsv`.

Licensed under the BSD 2-Clause License (text below). The project's LICENSE file leaves the copyright
line as the template's `<YEAR>, <COPYRIGHT HOLDER>`.

## mejrs/data_osrs

Source: [mejrs/data_osrs](https://github.com/mejrs/data_osrs), which declares no licence.

The `STAIRS` rows of `transports.tsv` (where each staircase is clicked from and where it puts you) are
taken from the crowdsourced player movements in `transports_osrs.json`, keeping moves seen at least
100 times. The wing staircases were checked against the Shortest Path plugin's transports, and the
staircase between the top floor and the middle-floor central ring, which Shortest Path lacks,
against the object placements in `locations/2785x.json`.

## BSD 2-Clause License

```
Redistribution and use in source and binary forms, with or without
modification, are permitted provided that the following conditions are met:

1. Redistributions of source code must retain the above copyright notice, this
   list of conditions and the following disclaimer.

2. Redistributions in binary form must reproduce the above copyright notice,
   this list of conditions and the following disclaimer in the documentation
   and/or other materials provided with the distribution.

THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS"
AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE
IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE
DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT HOLDER OR CONTRIBUTORS BE LIABLE
FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR CONSEQUENTIAL
DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR
SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER
CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY,
OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE
OF THIS SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
```
