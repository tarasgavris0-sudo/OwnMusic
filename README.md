# OwnMusic

A Minecraft mod for **1.12.2, 1.14.4 - 1.20.6, 1.21.1 - 1.21.11 and 26.1 - 26.4** that replaces the vanilla
background music (menu, overworld, nether, end and individual biomes) with your
own tracks from a folder. Drop files in, they play. No resource pack, no manual
JSON.

## Supported Minecraft versions

| Minecraft | Fabric | Forge | NeoForge |
| --- | --- | --- | --- |
| 1.12.2 | no | yes | no (NeoForge did not exist yet) |
| 1.14.4, 1.15.2 | yes | not shipped yet | no (NeoForge did not exist yet) |
| 1.16.5 | yes | yes | no (NeoForge did not exist yet) |
| 1.17.1 | yes | yes | no (NeoForge did not exist yet) |
| 1.18.2 | yes | yes | no (NeoForge did not exist yet) |
| 1.19.2, 1.19.4 | yes | yes | beta only |
| 1.20 - 1.20.1 | yes | yes | no (NeoForge did not exist yet) |
| 1.20.2 | yes | yes | yes |
| 1.20.3 | yes | yes | beta only |
| 1.20.4 | yes | yes | yes |
| 1.20.5 | yes | not released | beta only |
| 1.20.6 | yes | yes | yes |
| 1.21.1 | yes | yes | yes |
| 1.21.2 | yes | not released | beta only |
| 1.21.3 - 1.21.5 | yes | yes | yes |
| 1.21.6, 1.21.7 | yes | yes | beta only |
| 1.21.8 | yes | yes | yes |
| 1.21.9 | yes | yes | beta only |
| 1.21.10, 1.21.11 | yes | yes | yes |
| 26.1, 26.1.1 | yes | yes | beta only |
| 26.1.2 - 26.3 | yes | yes | yes |
| 26.4 | yes | yes | beta only |

A loader is only shipped when it has a proper (non-beta) release for that
Minecraft version. Forge never released 1.21.2, so that version is Fabric only.
Forge for 1.14.4 - 1.15.2 is not shipped yet (mapping names differ from the
shared Mojang-name source); those versions are Fabric only for now.

## Features

- Automatic folder scanning - new files are picked up within a few seconds.
- Separate playlists for menu, world, dimensions and biomes.
- Replaces vanilla music instead of stacking on top of it (configurable).
- Shuffle, volume multiplier, gap between tracks and edge fade.
- One codebase, three jars: **Fabric**, **classic Forge**, **NeoForge**.

## Supported formats

| Format | Status |
| --- | --- |
| `.ogg` (Vorbis), `.oga` | supported (Minecraft's built-in JOrbis) |
| `.opus` | supported (Concentus + our Ogg reader) |
| `.mp3` | supported (JLayer, bundled) |
| `.wav` | supported (Java sound API) |
| `.flac` | supported (jFLAC, bundled) |
| `.m4a`, `.aac` | supported (JAAD, bundled) |

## Music folder

On first launch the mod creates:

```
config/ownmusic/
  config.json       <- optional settings, created with defaults
  music/            <- put your tracks here
```

Inside `music/`, folder names decide where a track plays:

```
music/
  menu/song.ogg              main menu
  world/song.mp3             overworld
  nether/song.mp3            the nether
  end/song.ogg               the end
  biome/plains/song.ogg      plains biome
  biome/minecraft/desert/    desert biome (namespace folder also works)
  song.wav                   fallback, can play in any context
```

Files directly in `music/` are a shared fallback added to every playlist.
Biome folders use the biome resource path, so `minecraft:plains` can be
written as `biome/plains/` or `biome/minecraft/plains/`.

## Config

`config/ownmusic/config.json` is generated automatically. You only need to
edit it if you want to change behaviour:

```json
{
  "enabled": true,
  "mode": "replace",
  "shuffle": true,
  "volumeMultiplier": 1.0,
  "rescanSeconds": 5,
  "gapSeconds": 1.0,
  "fadeSeconds": 0.1,
  "debug": false
}
```

`mode` can be `replace` (vanilla music is silenced) or `additive` (both play).

## Debug log

Set `"debug": true` in `config.json` and the mod writes
`config/ownmusic/debug.log`. A fresh file is created on every launch; the
previous one is kept as `debug.log.old`.

The log records everything needed to understand a silent or broken setup:

- config values and platform at startup;
- every music file found, its size and its playlist;
- which playlist matched the current context (menu, world, nether, end, biome);
- which track was picked, why, and its decoder/format/sample rate;
- OpenAL output device, gain, and a heartbeat every 30 seconds showing
  `state=PLAYING` plus the playback position;
- vanilla music suppression, sound engine reloads, decoder and OpenAL errors.

If music is not heard, this file shows whether the mod actually started a
track (then the problem is the mixer or volume) or never got that far.
Turn `debug` off afterwards to stop writing the file.

## Building

Requires JDK 8 for 1.12.2 and 1.14.4 - 1.16.5, JDK 16+ for 1.17.1, JDK 17 for 1.18.2 -
1.20.4, JDK 21 for 1.20.5 - 1.21.x, and JDK 25 for 26.x. Each Minecraft version
lives in its own folder under `versions/`. The 1.12.2 port is a standalone
legacy Forge (ForgeGradle 2.3 / Gradle 4.9) build.

```bash
cd versions/1.21.1
./gradlew build
```

```bash
cd versions/26.3
JAVA_HOME=/path/to/jdk-25 ./gradlew build
```

The loaders built for a version are declared by the `loaders` property in that
version's `gradle.properties` (for example `loaders=fabric,forge`), so versions
without a stable loader release simply skip that loader.

Output jars:

- `versions/1.21.1/fabric/build/libs/ownmusic-fabric-1.21.1-<version>.jar`
- `versions/1.21.1/forge/build/libs/ownmusic-forge-1.21.1-<version>.jar`
- `versions/1.21.1/neoforge/build/libs/ownmusic-neoforge-1.21.1-<version>.jar`

Install only the jar matching your Minecraft version and mod loader.

## Repository layout

```
versions/
  1.14.4/  ... older ports (Fabric only where noted above)
  1.20/
  1.20.1/
  ...
  26.4/
    common/    shared code and mixins
    fabric/    Fabric entry point
    forge/     classic Forge entry point
    neoforge/  NeoForge entry point (only where present)
```

No publishing or Git tags/releases are done automatically; releases are
created by hand when a version is tested.

## GitHub Actions

The `Build` workflow builds every folder under `versions/` in parallel and
uploads the jars as artifacts (one bundle per Minecraft version). It runs on
pushes to `main` and on pull requests. You can also start it manually from the
Actions tab.

## Licenses

- **This mod:** MIT, see `LICENSE`.
- **Bundled libraries (all permissive, bundled only in the built jar):** `JLayer` (LGPL-2.1+),
  `Concentus` (BSD-3-Clause), `jFLAC` (Apache-2.0 / LGPL-2.1), `JAAD` (Public Domain).
  Full license texts and notices are in `THIRD_PARTY_NOTICES.md` and the
  `COPYING.*` / `NOTICE_*` files.