# Civilis – Millénaire Compat

[![CurseForge](https://img.shields.io/badge/CurseForge-Civilis--Mill%C3%A9naire%20Compatibility-f16436)](https://www.curseforge.com/minecraft/mc-mods/civilis-millenaire-compatibility)

A lightweight **NeoForge 1.21.1** compatibility mod that makes **Millénaire** villages count as
**Civilis** "civilized areas".

**Download:** [CurseForge](https://www.curseforge.com/minecraft/mc-mods/civilis-millenaire-compatibility)

## What it does

Civilis (`civil`) suppresses hostile-mob spawning in civilized areas and surfaces those zones on
maps, but it has no knowledge of Millénaire villages on its own. This add-on bridges the two: it
periodically scans Millénaire's villages and registers each one's bounds with Civilis through its
public `BaseScoreApi`. The result, inside every Millénaire village (and, optionally, lone buildings):

- 🛡️ **Hostile mobs are suppressed** inside the village bounds.
- 🗺️ **Villages show as civilized zones** on Civilis-supported minimaps (JourneyMap / Xaero) and the
  vanilla map tint.
- 💬 **The Civilis zone-transition popup** ("Entering Civilized Area") fires when you walk into a
  village.

Sources are kept in sync as villages grow and are removed when a village is gone. No mixins are used —
everything goes through public APIs and a throttled server tick.

## Requirements

Both must be installed alongside this mod:

| Mod | Required version |
| --- | --- |
| [Civilis](https://modrinth.com/mod/civillis) (`civil`) | 2.0+ for MC 1.21.1 |
| Millénaire (`millenaire`) | 9.0+ for MC 1.21.1 |

For the minimap zone overlay you also need a supported minimap mod (JourneyMap or Xaero's Minimap).

## Configuration

A `config/civmillenaire-common.toml` is generated on first run:

| Option | Default | Meaning |
| --- | --- | --- |
| `enabled` | `true` | Master switch. |
| `villageCivilizationScore` | `2.0` | Civilization score per village (Civilis clamps to [-2.0, 2.0]). |
| `refreshIntervalTicks` | `100` | How often (ticks) villages are re-synced. 20 ticks = 1 s. |
| `horizontalMargin` | `8` | Extra blocks around each village's bounds. |
| `fullHeight` | `false` | If true, the zone covers the whole world column (caves included). |
| `verticalRadius` | `32` | When `fullHeight` is false, half-height of the zone around the village center. |
| `includeLoneBuildings` | `true` | Also register Millénaire lone buildings (trade outposts, etc.). |
| `loneBuildingRadius` | `12` | Horizontal radius of the zone around each lone building. |
| `enhanceZoneHud` | `true` | Lower Civilis' zone-HUD sensitivity so villages trigger the popup (permissive-only). |
| `zoneHudStrongRatio` | `0.5` | Target for Civilis' `zoneReceiptStrongCivilizedRatio` when `enhanceZoneHud` is on. |
| `zoneHudRequiredCount` | `3` | Target for Civilis' `requiredCountEnter` when `enhanceZoneHud` is on. |

> **Note:** Civilis ships with blank zone-HUD labels. To see popup text, set
> `simple.zoneHud.label.civilized=...` (and `wilderness`, etc.) in `config/civil.properties`.

## Building from source

This mod compiles against the Civilis and Millénaire jars as `compileOnly` dependencies. Place them
in `run/mods/` (the build expects `civillis-neoforge-2.0.0-release+mc1.21.1.jar` and
`millenaire-9.0.0-dev-preview.9.jar`; adjust the paths in `build.gradle` if your filenames differ),
then:

```bash
./gradlew build
```

The output jar lands in `build/libs/`. The Civilis and Millénaire jars are **not** bundled — they are
referenced at compile time only and loaded at runtime from the user's mods folder.

> CI building is not provided because the build requires the Civilis and Millénaire jars, which are
> not redistributable.

## License

All Rights Reserved (see `LICENSE`).
