# Minecart Mania - Development Guide

For what the mod is and how it plays, see [README.md](README.md).

## Installation

Install server-side alongside its declared dependencies (see `fabric.mod.json`); connecting
clients need only Pandorical. Version targets live in `gradle.properties` (Minecraft, loader,
Fabric API) and `fabric.mod.json` (Java).

## Art

`generate_textures.py` cuts every texture out of the vanilla jar by rule: the wooden rail is
the iron rail turned to plank, the copper powered rail is the gold one turned to copper, the
crossing is a rail laid over a rail. `generate_models.py` writes the three-dimensional rail templates, the
diagonal chords, and every model and blockstate. `generate_icon.py` makes the icon. All three
are deterministic; re-run them after a Minecraft version bump.

## The station

`generate_station.py` writes the five village station templates into
`data/minecart-mania-justfatlard/structure/`, byte for byte the same on every run; the blocks it
prints are what `integration/Station.materials` asks the builders for, roughly. `Station` registers
them with Village Builder by reflection, all in one limit group so a village builds one, and the
`StationInVillages` gametest puts each up through Village Builder's own placement and pulls its
lever. The game tests load `../village-builder`'s jar, so build it first. With `-Ppictures`,
`StationShowcase` takes the village page's picture, `screenshots/station`: the plains station in a
seeded world, a cart at the platform and the mason on it, cropped with `mc-shots --crop 600,250,1320,790`.

## The mason's lessons

With Village Quests loaded, `integration/MasonLessons` registers the mason's seven railway lessons
through its `LessonApi`, compiled against `../village-quests` as a subproject. Lessons 2 to 6 look
at what is built within 8 blocks of the player as they talk, never loading a chunk; the last checks
the Cut and Cover advancement. `MasonTeaches` covers the registration and the checks.
