# Winter Sky and Aurora

Client-side Fabric mod for Minecraft 26.3 and 26.4. Authors: GLCHD, Grok.

Animated Northern Lights (aurora borealis) across the night sky, plus gentle frosty breath puffs. Everything is drawn only on your own screen, so it works on any server and nobody else sees it.

## Features
- **Aurora borealis:** glowing, animated curtain ribbons that wave, drift and shimmer across the sky. By default they appear only at night, fading in smoothly at dusk and out at dawn. **Always on** shows them during the day too.
- **Color palettes:** Emerald Frost, Holiday Red & Green, Arctic Violet, or Custom (primary = bottom, secondary = middle, accent = tips, picked with the color picker).
- **Sliders:** ribbon intensity (brightness), animation speed, number of ribbons (1-6).
- **Frosty breath puffs:** small cloud puffs in front of you every few seconds, with a frequency slider and an optional "only in cold (snowy) biomes" setting. Skipped underwater.
- Options to fade the aurora out while it rains or snows, and to show it only in the Overworld.
- Dark clickable ui-kit settings screen, registered in Mod Hub and Mod Menu.

## Commands and controls
- `/aurora` - open the settings screen
- `/aurora toggle` - whole mod on/off
- `/aurora palette <emerald|holiday|arctic|custom>` - pick a color palette (`/aurora palette` shows the current one)
- `/aurora always` - always-on (day and night) on/off
- `/aurora sky` - aurora on/off
- `/aurora breath` - frosty breath puffs on/off
- Settings key: unbound by default (bind it in Options > Controls > Key Binds > Winter Sky and Aurora)

## Settings (config/winter_sky_and_aurora.json)
Master on/off, aurora on/off, always on, palette, 3 custom colors, intensity, speed, ribbons, fade in rain, Overworld only, breath puffs, puff frequency, cold biomes only.

## Notes
- No mixins: the ribbons are submitted through Fabric's level render event as glowing quads that follow the camera, kept inside the far plane and in front of the render-distance fog. Terrain in front of them hides them.
- Not yet tested inside a running game (compile-verified on 26.3 and 26.4, plus the plain-Java self-test).

## Build
`./gradlew build` (Java 25). `./selftest.sh` runs the plain-Java self-tests. The 26.4 build is in `26.4/`.
