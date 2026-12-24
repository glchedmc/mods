# Mob Tower Defense

Client-only Fabric mod: tower defense inside Minecraft with real 3D mob models, plus Online Versus with a matchmaking queue.

- 5 defender towers: Snow Golem (slow), Skeleton Archer (long range), Iron Golem (AoE slam + knockback), Blaze (burn DoT), Evoker (fang burst). Click a placed tower to upgrade Lv.1 to Lv.3 or sell it; range ring on hover/select.
- 9 enemy types: Zombie, Husk, Spider, Skeleton, Creeper, Pillager, Witch (regenerates), Ravager, Warden boss, across 15 waves + Endless.
- 3 maps: Plains Village, Nether Fortress, Deep Dark.
- 1x/2x speed, Auto-Wave, Pause, lives, emeralds, wave counter and next-wave preview.
- Online (any server, hidden /msg `~mtd1~` packets, no plugin): Join Queue matchmaking, Challenge Player with MOD/? badges, Accept/Decline banner and clickable chat toast, Versus with shared map + wave seed, live opponent status and Send Rush Mobs (Spider Swarm, Creeper, Ravager).
- Stats and per-map high scores in `config/mobtowerdefense.json`.
- `/mobtd`, `/mobtd queue`, `/mobtd new`, `/mobtd settings`, keybinds (Options > Controls), Mod Menu, Mod Hub.

Authors: GLCHD, Grok. License: MIT.

Self-test (plain Java, no Minecraft launch): `./selftest.sh`
