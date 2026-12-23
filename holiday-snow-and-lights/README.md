# Holiday Snow and Lights

Festive client-side fun that works on any server. Client-side Fabric mod for Minecraft 26.3 and 26.4. Authors: GLCHD, Grok.

Everything is drawn only on your own screen, so nothing is sent to the server and other players don't see it.

## Features
- **Festive snowfall:** gentle snowflake particles around you in the Overworld in any biome, whatever the weather. Snow density slider, "Only outdoors (under open sky)" vs everywhere, Overworld-only toggle, and an option to skip it while it is already snowing.
- **Twinkling holiday lights:** scans nearby loaded blocks (cached, rescanned every few seconds or when you move, so it stays lag-free) for spruce leaves, lanterns, fences and spruce logs, and draws softly glowing, gently twinkling bulbs and ornaments on them. Color presets: Classic Christmas, Winter Frost, Warm Gold, or 4 custom colors. Radius, density, twinkle speed and per-block-type toggles.
- **Santa hats:** a small red-and-white Santa hat with white trim and a fluffy pom-pom above players' heads (on by default). Separate toggles for mobs and for yourself (third person), plus a hat size slider.
- **Countdown HUD:** a dark-glass festive corner card with twinkling light dots showing e.g. "2d 13h until Christmas", "Merry Christmas!" on Dec 25, the countdown to New Year's from Dec 26-31, and "Happy New Year!" on Jan 1. Corner, offsets, scale and accent color are adjustable.
- **Holiday chime:** the "Play Holiday Chime" button (or `/holiday chime`) plays the Jingle Bells opening on note-block bells, only on your client.

## Commands
- `/holiday` or `/festive` - open the settings screen
- `/holiday toggle` - whole mod on/off
- `/holiday snow` - snowfall on/off
- `/holiday hats` - Santa hats on/off
- `/holiday lights` - twinkling lights on/off
- `/holiday chime` - play the holiday bell chime

The settings screen also opens from Mod Hub, Mod Menu, or an unbound key.

## Settings (config/holiday_snow_and_lights.json)
Master on/off, snowfall (density, outdoors only, Overworld only, skip when snowing), lights (radius, density, twinkle speed, color preset, custom colors, leaves/lanterns/fences/logs), Santa hats (players, mobs, self, size), countdown HUD (corner, offsets, scale, accent), chime volume.

## Build
`./gradlew build` (Java 25). `./selftest.sh` runs the plain-Java self-tests. The 26.4 build is in `26.4/`.
