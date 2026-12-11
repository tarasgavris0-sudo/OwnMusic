# OwnMusic

A Minecraft mod for **1.21.1 – 1.21.11 and 26.1 – 26.4** that replaces the vanilla
background music (menu, overworld, nether, end and individual biomes) with your
own tracks from a folder. Drop files in, they play. No resource pack, no manual
JSON.

## Supported Minecraft versions

| Minecraft | Fabric | Forge | NeoForge |
| --- | --- | --- | --- |
| 1.21.1 | yes | yes | yes |
| 1.21.2 | yes | not released | beta only |
| 1.21.3 – 1.21.5 | yes | yes | yes |
| 1.21.6, 1.21.7 | yes | yes | beta only |
| 1.21.8 | yes | yes | yes |
| 1.21.9 | yes | yes | beta only |
| 1.21.10, 1.21.11 | yes | yes | yes |
| 26.1, 26.1.1 | yes | yes | beta only |
| 26.1.2 – 26.3 | yes | yes | yes |
| 26.4 | yes | yes | beta only |

A loader is only shipped when it has a proper (non-beta) release for that
Minecraft version. Forge never released 1.21.2, so that version is Fabric only.

## Features

- Automatic folder scanning — new files are picked up within a few seconds.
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
  "fadeSeconds": 0.1
}
```

`mode` can be `replace` (vanilla music is silenced) or `additive` (both play).

## Building

Requires JDK 21 for 1.21.x and JDK 25 for 26.x. Each Minecraft version lives in
its own folder under `versions/`.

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
  1.21.1/          one complete, self-contained project per Minecraft version
    common/        shared code: scanner, decoders, OpenAL player, scheduler, mixins
    fabric/        Fabric entrypoint and metadata
    forge/         Forge entrypoint and metadata
    neoforge/      NeoForge entrypoint and metadata
```

New Minecraft versions are added as new folders under `versions/`, so all
supported loaders for a version are built together without extra Git branches.

Mojang official mappings plus Parchment are used throughout, which makes
porting to newer Minecraft versions easier. Minecraft 26.x is unobfuscated, so
those ports skip mappings and Parchment entirely. The sound engine state is
read through a mixin accessor instead of hardcoded reflection names.

## License

OwnMusic code is [MIT](LICENSE).

Bundled third-party code (all bundled via Jar-in-Jar / Fabric `include`):

- **JLayer 1.0.1** — LGPL 2.1, MP3 decoding
- **Concentus 1.0.2** — BSD 3-Clause, Opus decoding
- **jFLAC 1.5.2** — LGPL 2.1, FLAC decoding
- **JAAD 0.9.4** — Apache 2.0, M4A/AAC decoding

Full license texts are [COPYING.LGPL](COPYING.LGPL),
[COPYING.APACHE](COPYING.APACHE) and [NOTICE](NOTICE). OGG Vorbis decoding
uses Minecraft's own JOrbis classes, not a bundled copy.

You are responsible for having the rights to any audio files you add.
