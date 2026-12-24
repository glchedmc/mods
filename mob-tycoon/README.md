# Mob Tycoon

Client-only Fabric mod for Minecraft 26.3: an idle tycoon inside Minecraft, plus online 3-minute 1v1 Tycoon Sprints with a matchmaking queue.

## Solo tycoon
- Click the big block (or press Space) to mine emeralds. 8% of clicks are critical hits worth 7x.
- The block grows as you earn: Oak Log, Stone, Iron Ore, Gold Ore, Diamond Ore, Emerald Ore, Ancient Debris, Beacon. Each tier raises emeralds per click.
- Hire and level up 8 mob workers that produce emeralds per second, shown as real 3D mob models in the Worker Bay: Allay, Villager, Snow Golem, Bee, Fox, Iron Golem, Blaze, Warden. Production doubles at levels 10, 25 and 50.
- Buy amounts 1x, 10x or Max (press B to cycle).
- Pickaxe upgrades from Bare Hands to Wooden, Stone, Iron, Golden, Diamond and Netherite, each multiplying click power.
- Golden Emeralds appear now and then: catch one for 5x production for 20 seconds.
- Offline earnings while the game is closed (50% rate, up to 8 hours).
- Beacon Prestige resets the run for permanent stars (+10% each).

## Online Tycoon Sprints
- Works on any multiplayer server through hidden whisper packets (`/msg`, `/tell` or `/w`), no server plugin needed.
- Join Queue matchmaking, or challenge a player from the online player list (MOD / ? badges).
- Accept/Decline banner and chat prompts for incoming challenges.
- Both players start from zero with the same Golden Emerald timing; the highest net worth after 3:00 wins. Your solo tycoon is never changed by a sprint.
- Live score strip, rematch, and a sprint record (wins / played, best net worth).

## Controls and commands
- `/tycoon` opens your tycoon, `/tycoon queue` joins matchmaking, `/tycoon online` opens the online tab, `/tycoon settings` opens settings.
- `/tycoon challenge <player>`, `/tycoon accept <player>`, `/tycoon decline <player>`.
- Optional keybinds under Options > Controls > Mob Tycoon. Mod Menu and Mod Hub support.
- Settings, solo save and sprint stats are stored in `config/mobtycoon.json`.

Requires Fabric Loader and Fabric API, Java 25.

Authors: GLCHD, Grok. License: MIT.

Self-test (plain Java, no Minecraft launch): `./selftest.sh`
