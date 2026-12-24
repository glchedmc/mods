# In-Game Pixel Art Studio 1.0.0

Client-only Fabric mod for Minecraft 26.3 (this folder) and 26.4 (`26.4/`). Authors: GLCHD, Grok. License: MIT.

A pixel art studio and online Pictionary game inside Minecraft.

## Features
- Canvases: 16x16 (default), 24x24, 32x32, with row/column coordinate rulers.
- Real block palette: 24 vanilla blocks (concretes, terracottas, obsidian, gold, emerald and diamond blocks), shown with their real item icons.
- Tools: Pencil (Bresenham line interpolation so fast drags never leave gaps), Eraser (or right-click), Fill Bucket, Eyedropper (tool or Alt-click), Mirror X for symmetric art, Undo/Redo (40 steps), Clear, Grid Lines toggle.
- Build Blueprint: shopping list of the blocks needed to build the art in survival, sorted by count, with a total.
- Gallery: save up to 12 artworks in `config/pixelartstudio.json` (right-click to delete), 3 starter templates (Creeper Face, Diamond Sword, Heart). The current canvas is restored when you reopen the studio.
- Export PNG: one click writes a crisp 16x-per-pixel PNG to `screenshots/pixelart/art_<timestamp>.png` with a confirmation toast.
- Online Pictionary (2 players, 4 rounds, roles swap each round, Rematch): 80 Minecraft prompts, 16x16 canvas, delta-encoded stroke packets streamed live to the guesser, in-screen guess box with closeness feedback and time-based points (100 down to 20, +40 for the drawer). Hidden `/msg` protocol `~pas1~` with Join Queue matchmaking, Find Mod Users and direct challenges with Accept/Decline.
- Settings screen in the dark themed style, Mod Menu hook, Mod Hub on/off control, unbound keybinds.

## Commands
- `/pixelart` - open the studio
- `/pixelart queue` - join Pictionary matchmaking
- `/pixelart online` - open the online lobby
- `/pixelart challenge <player>`, `/pixelart accept <player>`, `/pixelart decline <player>`
- `/pixelart settings` - open settings

## Studio shortcuts
B pencil, E eraser, F fill, I eyedropper, M mirror, G grid, Ctrl+Z undo, Ctrl+Y / Ctrl+Shift+Z redo, Ctrl+S save, right-click erase, Alt-click pick colour.

## Build
`GRADLE_OPTS=-Xmx3G JAVA_HOME=/workspace/mc/jdk-25.0.5+8 ./gradlew build --no-daemon` then `./selftest.sh`.
