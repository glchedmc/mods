# Holiday Gift Boxes

Festive client-side gift wrap for Minecraft Java 26.3 and 26.4, by GLCHD and Grok. Works on any server: everything is drawn only on your screen, and nothing is sent to the server.

## What it does

- Wraps loaded **chests, trapped chests, ender chests, barrels and shulker boxes** in 3D gift ribbons: two crossing bands that run over the top and down the sides, plus a bow on top (knot, two loops and two tails). Double chests are wrapped as one big gift.
- **Color presets:** Classic Red/Gold, Pine Green/Silver, Icy Blue/White, and Rainbow. In Rainbow, each container gets its own color chosen from its position, so it never flickers.
- **Sparkles when a container opens** (optional): a small burst of sparkle particles above a chest, barrel or shulker box as it starts to open. This also happens when another player opens it nearby.
- Shulker box ribbons grow with the lid as the box opens.

## Controls

- `/holidaygifts` opens the settings screen. Also `/holidaygifts settings`.
- `/holidaygifts toggle` turns the gift wrap on or off.
- `/holidaygifts sparkles` turns the opening sparkles on or off.
- `/holidaygifts preset <classic|pine|icy|rainbow>` picks the colors.
- **Open Holiday Gift Boxes Settings** keybind in Options > Controls (unbound by default).
- Mod Hub and Mod Menu both show the mod and open its settings.

## Settings

Dark settings screen with: master on/off, color preset, ribbon width, opacity, glow, top bow on/off, distance (8-64 blocks), per-container toggles (chests, trapped chests, ender chests, barrels, shulker boxes), sparkles on/off and sparkle amount. Saved to `config/holiday_gift_boxes.json`.

## Notes

- Ribbons and bows are made of axis-aligned boxes, so the bows are blocky rather than curved.
- Copper chests are not wrapped (only the container types listed above).
- Only containers in loaded chunks within the distance setting are wrapped.
- Not yet tried inside a running game; it has been compile-checked and self-tested only.

## Building

`./gradlew build` (26.3 at the root, 26.4 in `26.4/`). `./selftest.sh` runs the plain-Java self-test. `./port264.sh` rebuilds the 26.4 port from the 26.3 source.
