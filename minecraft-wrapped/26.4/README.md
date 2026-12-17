# Minecraft Wrapped 1.0.2

Your Minecraft year as a Spotify Wrapped / Apple Music Replay-style slideshow, inside the game. It searches the whole computer for Minecraft data from every launcher and puts it all together.

- **Open it:** `/wrapped` (slideshow), `/wrapped settings` (Settings & Scan), `/wrapped rescan`, the small **✦ Wrapped** button in the top-left of the title screen and pause menu, Mod Hub (F8) or Mod Menu. There is also an optional key (unbound by default, so it clashes with nothing; set it in Options > Controls).
- **Finds data from any launcher:** Official, CurseForge, Modrinth App, Prism, MultiMC, PolyMC, ATLauncher, GDLauncher, Lunar, Badlion, Feather, Technic, FTB, TLauncher, Saturn (`~/Library/Application Support/Saturn Client`, also Saturn Lite and the old Glass Launcher folder), the game you are running, extra folders you add, and (Deep Home Scan, on by default) any folder in your home folder that looks like Minecraft. macOS, Windows and Linux paths are all checked. Symlinks are followed with loop protection, and the same folder, world, log, stats file or screenshot is never counted twice.
- **Reads:** world stats (`saves/*/stats`, modern and pre-1.13), `level.dat` (name, last played, mode, hardcore, days, version), game logs (`.log` and `.log.gz`: sessions, play time, active days, streaks, peak hour and day, monthly activity, servers joined, versions), advancements, screenshots, mods (`fabric.mod.json`, `quilt.mod.json`, `mods.toml`, `neoforge.mods.toml`, or the file name) and `servers.dat`.
- **Timeframe:** this year, any other year found in your data, or All Time (Timeframe button in the slideshow, or Settings).
- **Slides:** Welcome (launchers, game folders, worlds), Time Played, Your Play Style (archetype such as The Deep Miner, The Mob Slayer, The World Hopper, The Mod Architect, The Night Owl, The Marathon Runner, The Master Builder), Blocks Mined, Combat, On the Move, Worlds & Servers, Launchers & Mods, Activity & Memories, and a summary card. Click left/right or use the arrow keys, Space pauses, Esc closes. **Save Card** on the last slide saves `screenshots/wrapped-....png`.
- **Settings & Scan:** scan status, Re-scan Computer, timeframe, Deep Home Scan and depth, auto-advance and seconds per slide, the menu button toggle, extra folders, and a list of every folder found with its launcher and counts.

Client-side only. It only reads files; nothing is changed or sent anywhere. The scan runs on a background thread so the game never freezes.

Notes: world stats files are lifetime totals, so in a single-year view a world's stats count for the year it was last played. Hours played is the larger of world-stats time and game-log time (logs also cover servers). On macOS the first scan may ask to allow access to Documents, Desktop or Downloads. In 26.4 the Memories slide shows no screenshot thumbnails (26.4 changed how GUI textures work); the count and chart still show.

`./selftest.sh` runs a plain-Java test of the scanner and parsers on fake launcher folders (no Minecraft needed).

## Music (1.0.2)

The slideshow plays a looping music disc track while it is open, Pigstep by default, and stops it when it closes. Vanilla background music is stopped so it does not play over the track. The music button in the bottom bar shows the track: click it to mute or unmute, right-click it to switch to the next track. Settings & Scan has a Music section with Previous/Next track buttons and a volume slider (70% by default). Tracks: Pigstep, Otherside, Creator, Creator (Music Box), Relic, Precipice, Tears, Lava Chicken, 5, Mellohi, Chirp, Stal, Cat, Blocks, Wait, and Off.

Authors: GLCHD, Grok.
