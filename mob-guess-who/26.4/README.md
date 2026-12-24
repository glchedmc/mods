# Mob Guess Who

Client-only Fabric mod for Minecraft 26.4: Guess Who inside the game, played with Minecraft mobs, against an AI or online against other players with the mod (matchmaking queue or direct challenges).

- 6x4 board of 24 mobs, each shown as a real 3D vanilla mob model: Creeper, Zombie, Skeleton, Spider, Enderman, Blaze, Ghast, Piglin, Slime, Witch, Villager, Iron Golem, Snow Golem, Wolf, Cat, Fox, Axolotl, Bee, Allay, Warden, Ravager, Cow, Sheep, Pig. Models turn to follow the mouse.
- Pick your secret mob (or Random), then take turns asking yes/no trait questions or making a final guess. Eliminated cards flip down automatically, or flip them yourself with Manual flip.
- 18 trait questions in 5 groups: Behaviour (hostile, passive, neutral), Home (Overworld, Nether, End / Deep Dark), Body (undead, flies, 4+ legs, aquatic), Abilities (boss / mini-boss, tameable, burns in sun, ranged attack, drops food), Colors (green, dark, bright).
- AI difficulty: Easy (mostly random questions), Normal (usually asks the best split question), Smart (always picks the question that splits the remaining mobs closest to 50/50 and guesses when 2 or fewer remain).
- Online multiplayer on any server, no plugin needed: game data is sent as hidden private messages (`/msg` by default, whisper command configurable) marked `~mgw1~`, and those messages are hidden from chat. Both players need the mod.
  - Join Queue matchmaking: get paired automatically with the next player waiting in the queue.
  - Challenge Player directly, with Accept/Decline for incoming challenges, rematch and leave.
- Stats in `config/mobguesswho.json`: games played, wins, losses, AI wins, online wins/losses, current and best streak, fewest questions to win. Settings include difficulty, manual flip, sounds, animated mobs, allow challenges and whisper command.
- Commands: `/guesswho`, `/guesswho queue`, `/guesswho new`, `/guesswho settings`, `/guesswho challenge <player>`, `/guesswho accept <player>`, `/guesswho decline <player>`. Also an optional keybind (Options > Controls, unbound by default), Mod Menu and Mod Hub.

Authors: GLCHD, Grok. License: MIT.

Self-test (plain Java, no Minecraft launch): `./selftest.sh`
