# In-Game Memory Match

Client-only Fabric mod for Minecraft 26.3 and 26.4: a memory card matching game inside Minecraft, solo or online 1v1 against other players with the mod (matchmaking queue or direct challenges).

## Solo
- Flip two cards per move to find matching pairs. Matched pairs stay face-up; mismatches flip back after a short peek.
- Board sizes: Easy (4x4, 8 pairs), Normal (6x4, 12 pairs), Hard (6x6, 18 pairs).
- Themes: 3D Mobs (real 3D vanilla mob models), Items (vanilla item icons) or Mixed.
- Consecutive matches build a combo streak; each match scores 100 x combo.
- Timer and move counter, with personal bests per board size (best time, fewest moves, best combo).

## Online 1v1
- Turn-based memory match on a shared seeded board. A match lets you go again; a mismatch passes the turn after the peek. The player with more pairs when the board is cleared wins.
- Opponent flips are shown live on your board.
- Works on any multiplayer server through hidden private messages (`/msg` by default, whisper command configurable) marked `~mmt1~`, which are hidden from chat. No server plugin needed; both players need the mod.
- Join Queue matchmaking, or challenge a player directly with Accept/Decline prompts, rematch and leave.
- Online record: played, wins, losses, ties.

## Controls and commands
- `/memory` opens the game, `/memory new` starts a new solo game, `/memory online` opens the online lobby, `/memory queue` joins matchmaking, `/memory settings` opens settings.
- `/memory challenge <player>`, `/memory accept <player>`, `/memory decline <player>`.
- Optional keybind (Options > Controls, unbound by default), Mod Menu and Mod Hub support.
- Settings and stats are stored in `config/memorymatch.json`: sounds, flip animation, default board size and theme, allow challenges, whisper command.

Requires Fabric Loader and Fabric API, Java 25.

Authors: GLCHD, Grok. License: MIT.

Self-test (plain Java, no Minecraft launch): `./selftest.sh`
