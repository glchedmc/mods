# Seed Map and Minimap

A client-side Fabric mod for **Minecraft Java 26.4** (Fabric Loader 0.20.1+, Fabric API 0.169.2+26.4, Java 25).
It adds a minimap, a full-screen world map and waypoints in the style of Xaero's Minimap / World Map, and one thing
they do not have: **type in the world's seed and the map fills in everything you have not explored yet**, using
vanilla's own world generator running locally on your machine.

Drop `seed-map-and-minimap-1.1.1+mc26.4.jar` into `mods/`. It is client-only: nothing is installed on servers and no packet is sent.

## Features

| Area | What you get |
|---|---|
| **Minimap** | Square or circle, rotate-with-player or north-locked. Rendered **at the real framebuffer resolution** (crisp at any GUI scale), sub-pixel smooth scrolling and rotation, anti-aliased round mask. Explored chunks drawn over **seed-predicted terrain** (so it keeps going beyond your render distance), hill shading, biome-tinted grass/foliage/water and water-depth tint. **Structure icons** (clustered), **mob icons** with facing, waypoints, compass, coordinates, biome name, **cave mode** (live layer when underground), zoom (Z/X), size/corner/opacity |
| **World map** (**M**) | Full-screen, drawn at native framebuffer resolution on a worker thread (panning never stalls a frame; old raster is re-projected until the new one lands = smooth zoom). Drag to pan, wheel to zoom about the cursor, hover read-out (coords, height, biome, explored/seed), tooltips, right-click menu (structure/waypoint, teleport if op, centre, copy), grid, terrain or **biome view**, **legend + filter panel** (**L**) |
| **Structures** | 22 kinds (village, outpost, mansion, monument, stronghold, ancient city, trial chambers, fortress, bastion, end city, temples, igloo, swamp hut, shipwreck, ruined portal, ocean ruin, buried treasure, trail ruins, fossil, mineshaft...). Predicted by running vanilla's own structure placement and `Structure.generate` for the seed (biome rules, terrain height, jigsaw layout), so positions are exact. Original 14x14 hand-drawn pixel icons, footprint outlines when zoomed in, level-of-detail + clustering (`+n` badges) when zoomed out, tooltips, per-kind toggles, click an icon to make a waypoint |
| **Mobs** | Per-type 8x8 head icons for ~20 common mobs, coloured category icons for everything else (hostile / neutral / passive / boss / players / items), facing tick, above/below arrows, hover names on the world map, per-category filters (legend and settings) |
| Persistence | Explored terrain is saved per world (`seedmap/sp_<world>` or `seedmap/mp_<server>`) and dimension as 512x512 region files with a built-in overview so zoomed-out views stay fast |
| Waypoints | **B** creates one at your feet, **U** lists them, edit name/XYZ/colour/visibility, automatic **death waypoints**, shown on both maps and as **in-world beacons**; teleport via `/tp` when you are op |
| **Seed support** | Seed box (number or text, same parsing as world creation) + world type (default / large biomes / amplified). Auto-filled in singleplayer from the integrated server. Works on multiplayer when you type the seed (ops can get it with `/seed`). Seed layer toggle (**N**). Real explored data always overrides the prediction, with a feathered blend at the border |
| Config | **Y** opens the settings screen (minimap, world map, waypoints, seed engine, layers: mob + structure filters); every key is rebindable under *Options > Controls > Key Binds > Seed Map* |

### Keybinds (defaults)
`M` world map - `B` new waypoint - `U` waypoint list - `Y` settings - `Z` / `X` minimap zoom in / out - `N` toggle seed layer - `-` toggle minimap.
In the map: drag = pan, wheel = zoom, `C`/Space = centre, `=`/`-` zoom, `G` grid, `L` legend, `B` waypoint at cursor.

## How seed rendering works

1. Vanilla's worldgen registries (noise, biomes, density functions, world presets) are loaded exactly like `WorldLoader` does, in the background (~0.5 s).
2. **Singleplayer:** the integrated server's *actual* chunk generator and registries are used (so data packs / custom world types are honoured). **Multiplayer:** the vanilla preset you choose (default / large biomes / amplified) plus the typed seed.
3. For each map tile (64x64 samples, step 4 blocks at the finest level up to 256 blocks per sample when far zoomed out) worker threads call the real `NoiseBasedChunkGenerator.getBaseColumn` and the biome source `createUncachedResolver`, find the surface/water/lava, and paint it using the surface block that biome would have, biome tints, water depth and hill shading. Coarse levels are queued first and the tile closest to the view first, stale requests are dropped when you move, results are cached in an LRU and on disk (`seedcache/`).
4. **Real data always wins:** pixels you have actually explored are drawn from your own scan (1 block/px); the seed layer only fills holes.

Cheap enough to stay responsive: ~230 us per column on one core; a 3,400-block-wide view settled in ~8 s from cold on the test machine (software rendering, 8 cores), instant from the disk cache afterwards.

## Verification (client gametest, `./gradlew runClientGameTest`, log in `docs/clientgametest.log`)
A real client joins a real in-process dedicated server (seed 12345, normal world) and then a singleplayer world. Checks that passed:

* **Structure prediction vs the server** (81x81 chunks = 1,296 x 1,296 blocks, compared with the structure starts the server really generated): **43 real, 43 predicted, 43 exact id + chunk matches, 0 spurious** (villages, shipwrecks, ruined portals, ancient cities, trial chambers, mineshafts, abandoned camps...). Prediction took ~2 s for the area on one core.
* **Terrain accuracy against real chunks** (48 random spots up to 2.5 km from spawn):
  * multiplayer / vanilla preset + typed seed: surface height exact **46/48** (47/48 within 2 blocks, mean error 0.67), biome **48/48**, land-vs-water 47/48, surface block 35/48, same map colour 36/48.
  * singleplayer / integrated server's generator (24 spots): height exact 23/24, biome 24/24, surface block 18/24.
  * The single miss in each is an **iceberg** (placed by a feature, not by the noise stage).
* UI/visual checks at 1280x720 (GUI scale 1, 2, 3), 1920x1080 (GUI scale 4) and 854x480: minimap square/round, rotating and north-up, four zoom levels, world map explored + seed fill, close-up with mobs, village footprint, tooltip, mid/far zoom with clustering, biome view, seed off, settings/waypoint/seed screens, death waypoint, region persistence.
* **Frame cost on the render thread** (software Vulkan, so pessimistic): world map ~1.7 ms idle, ~4-6 ms while panning fast over never-seen terrain; minimap ~2.4 ms per frame at 160 px. Terrain rasterisation, seed tiles and structure prediction all run on worker threads.
* Screenshots are in `docs/screenshots/`; the original 1.0 screenshots are kept in `docs/before/` for before/after comparison.

(The gametest needs a Vulkan driver; under Xvfb use mesa's lavapipe, e.g. `VK_ICD_FILENAMES=.../lvp_icd.json xvfb-run -a ./gradlew runClientGameTest`. Never recompile while it runs.)

## Limitations
* The seed layer predicts **terrain and biome surface only**: no trees, snow layers, ores, caves/ravines (carvers), or player builds. Underwater floor material is a guess from the biome (~75% correct). Icebergs and similar feature-placed blocks are not reproduced.
* Structure *positions, kinds and bounding boxes* are exact for the vanilla preset/seed; individual rooms/pieces are not drawn, only the footprint. Modded structures from other mods are not known to the engine. Data-pack structures are only honoured in singleplayer.
* Structures need the correct seed **and** world preset; on a server with custom worldgen they will be wrong, as will the terrain.
* Mineshafts are hidden by default (there are thousands); enable them in the legend or under Layers.
* The Nether seed layer is a horizontal slice at a fixed height (config). The Nether/End and large-biomes/amplified presets were not covered by the gametest.
* Cave mode is live-only and is drawn at GUI resolution, not native.
* Mobs are only those the client has loaded (your render distance), as on every client-side radar.
* Beacons are drawn in the HUD layer from the camera projection, not as world-space geometry, so terrain does not occlude them.
* Mod Menu integration is not implemented (settings open with `Y`). Mob head icons are simplified originals, not the game's textures.
* Colours: *accurate* mode averages the top-face texture of each block; *vanilla map* mode uses vanilla map colours.

## Credits / inspiration
Modelled on the feature set and look of **Xaero's Minimap and World Map**, which leads on Modrinth (~121M vs ~15.5M downloads for JourneyMap) while **JourneyMap** is the bigger one on CurseForge (~359M vs ~262M), so "most popular" depends on the platform. Xaero's mods are All Rights Reserved: no code or assets from them (or from JourneyMap) were copied, decompiled or used; everything here is written from scratch against Minecraft's own classes. Seed rendering is only possible because Mojang's worldgen is deterministic and data-driven.

## Building
`./gradlew build` (JDK 25) -> `build/libs/`. `tools/bench` contains the standalone benchmarks used while tuning the seed engine.
