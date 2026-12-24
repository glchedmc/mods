# In-Game Wordle

Client-only Fabric mod for Minecraft 26.3 and 26.4 by **GLCHD** & **Grok**.

## Features
- **6x5 Wordle Grid** with flip reveal animations, row shake on invalid guesses, and exact duplicate-letter Wordle scoring.
- **Three Modes**:
  - **Daily** — deterministic daily word from your local calendar date, auto-saves progress so you can resume today's board anytime.
  - **Unlimited** — endless random 5-letter English words with a **New Word** button.
  - **Minecraft** — endless 5-letter Minecraft words (BLOCK, CRAFT, GHAST, BLAZE, SCULK, TOTEM, ALLAY, etc.).
- **Dual Input** — type on your physical keyboard (`A-Z`, `Backspace`, `Enter`) or click the on-screen QWERTY keyboard with live key coloring.
- **Hard Mode** — enforces reusing revealed green and yellow hints.
- **High-Contrast / Colorblind Mode** & **Custom Tile Colors** in the dark settings screen.
- **Persistent Stats & Streaks** in `config/ingamewordle.json` (played, win %, current/max streak, 1-6 guess distribution).
- **Copy Result** — copies the classic spoiler-free emoji grid (`🟩🟨⬛` / `🟧🟦⬛`) to your clipboard.

## Commands
- `/wordle` — open In-Game Wordle
- `/wordle daily` — jump straight to Daily mode
- `/wordle unlimited` — jump straight to Unlimited mode
- `/wordle minecraft` — jump straight to Minecraft-word mode
- `/wordle settings` — open the dark settings screen
