# In-Game Uno

Client-only Fabric mod for Minecraft 26.3 and 26.4 by **GLCHD** & **Grok**.

## Features
- **Full official 108-card Uno deck**: Red, Yellow, Green and Blue (one 0, two each of 1-9, Skip, Reverse, Draw Two), plus four Wild and four Wild Draw Four. The discard pile is reshuffled automatically when the draw pile runs low.
- **4-player table**: You (bottom) vs. Alex (left), Steve (top) and Villager (right), with card-count badges, active-turn highlight and a clockwise / counter-clockwise direction indicator.
- **Uno-style cards** in the dark GUI: color faces, bold corner symbols, center symbols, hover lift and a bright highlight on playable cards.
- **Wild color picker** for Wild and Wild Draw Four.
- **UNO! button** (or the U key): press it with 2 cards, or right after reaching 1 card before the next player acts. Forgetting costs 2 cards (toggle).
- **Optional rules**: Stack Draw +2/+4, Draw Until Playable, AI Speed (Slow / Normal / Fast), AI Difficulty (Casual / Smart), Sound Effects.
- **Persistent stats** in `config/ingameuno.json`: games played, wins, current and best win streak, total cards played, UNOs called.

## Commands
- `/uno` — open the Uno table (resumes the current match)
- `/uno new` — deal a fresh match
- `/uno settings` — open the dark settings screen

Unbound keybinds for opening the game and settings are in Options > Controls. Mod Menu and Mod Hub (F8) are supported.
