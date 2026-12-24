# Ocean Battleship

Client-only Fabric mod: Minecraft-themed Battleship against an AI.

- 10x10 ocean grid, wooden fleet: Galleon (5), Caravel (4), Brigantine (3), Sloop (3), Oak Raft (2).
- Placement phase: hover preview (green valid / red invalid), click to place, click a placed ship to move it, `R` / right-click / Rotate button to rotate, Auto-Place, Clear, Start Battle.
- Battle phase: Your Fleet and Enemy Waters side by side with A-J / 1-10 labels, splash misses, fire hits, sunk-ship outlines and remaining fleet counters.
- AI: Easy (random), Medium (hunt-and-target), Hard (parity hunting + probability/axis-locked targeting). Selectable on the game screen and in settings.
- Optional Salvo Mode (one shot per remaining ship each turn).
- Stats and colors saved in `config/oceanbattleship.json`.
- `/battleship`, `/battleship settings`, `/battleship new`, keybind (Options > Controls), Mod Menu, Mod Hub.

Authors: GLCHD, Grok. License: MIT.

Self-test (plain Java, no Minecraft launch): `./selftest.sh`
