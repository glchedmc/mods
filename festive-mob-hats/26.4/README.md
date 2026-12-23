# Festive Mob Hats

A client-side mod for Minecraft 26.3 and 26.4 that puts 3D festive hats on nearby mobs. It only draws on your own screen, so it works on any server. Authors: GLCHD, Grok.

## Hats
- **Santa Hat** - red cone with a trim brim and pom-pom (colors adjustable).
- **Elf Hat** - green pointed hat with a gold band and a gold jingle pom.
- **Reindeer Antlers** - chunky sculpted 3D antlers, with an optional glowing red nose on friendly mobs.
- **Mixed** (default) - each mob gets one of the three, chosen from its UUID so it always keeps the same hat.

Hats sit flush on each mob's head using per-mob head calibration (villagers, iron golems, pigs, cows, sheep, wolves, cats, horses, foxes, creepers, endermen, humanoids and their babies) and follow the mob's head turning and looking up/down.

## Who wears them
Villagers & Wandering Traders, Golems, Passive mobs, and Hostile mobs are on by default. Other players are off by default so it doesn't double up with Holiday Cosmetics. You never get a hat yourself.

## Commands
- `/mobhats` - open the settings screen
- `/mobhats toggle` - turn the mod on or off
- `/mobhats style <mixed|santa|elf|antlers>` - choose the hat style

The screen also opens from Mod Hub, Mod Menu, or an unbound key.

## Settings (config/festivemobhats.json)
Master switch, hat style, red nose, per-category toggles, render distance (8-64 blocks), hat scale (0.5-2x), and colors for the Santa hat, Elf hat, trim, elf band, antlers and nose.

## Build
`./gradlew build` (Java 25). `./selftest.sh` runs the plain-Java self-tests. The 26.4 build is in `26.4/`.
