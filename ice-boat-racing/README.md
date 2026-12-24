# Ice Boat Racing

Client-only Fabric mod: top-down blue-ice drift boat racing inside Minecraft.

- 3 tracks: Frozen River, Nether Highway, and Glacier Circuit (with a split shortcut lane), plus boost pads, packed-snow shoulders and snow-wall barriers.
- 60 Hz blue-ice drift physics: the boat keeps its momentum while the bow turns, so steering and the space-bar handbrake build real drift slides. Boost pads raise top speed for a moment.
- Race and Time Trial modes with a 3-2-1-GO countdown, checkpoint-validated laps (no skipping) and split times.
- Personal-best ghost boat replays your best run on each track; best race time, best lap and recent runs are saved in `config/iceboatracing.json`.
- Online 1v1 races over the `~ibr1~` whisper protocol: Join Queue matchmaking, challenge players, synced countdown, live opponent boat, rematch.
- Controls: W/A/S/D or Arrows drive, Space handbrake, R restart, P pause, Esc pause/quit.
- Settings in the dark clickable menu: boat wood (Oak, Spruce, Birch, Cherry, Bamboo), steering sensitivity, ghost, drift particles, sound effects, records.
- `/boatrace`, `/boatrace settings`, `/boatrace online`, `/boatrace queue`, `/boatrace challenge <player>`, `/boatrace accept <player>`, `/boatrace decline <player>`, keybind (Options > Controls), Mod Menu, Mod Hub.

Authors: GLCHD, Grok. License: MIT.

Self-test (plain Java, no Minecraft launch): `./selftest.sh`
