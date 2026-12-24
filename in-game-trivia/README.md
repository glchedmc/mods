# In-Game Trivia

Client-only Fabric mod for Minecraft 26.3 and 26.4 by **GLCHD** & **Grok**.

A TV-quiz style trivia game right inside Minecraft, with 154 verified questions, speed-bonus scoring, streak multipliers, lifelines and online 1v1 battles with matchmaking.

## Features
- **154 verified questions** in five categories: **Mobs**, **Crafting & Items**, **Biomes & Structures**, **Redstone & Mechanics** and **Nether & End**. Every question has four answers, a difficulty tier (Easy / Medium / Hard) and a short fun fact shown after you answer.
- **Quiz-show presentation**: category badge, difficulty label, question counter, animated countdown timer bar that turns gold and red as time runs out, and four color-coded answer buttons (triangle, diamond, circle, square). Answer with keys `1`-`4`, the numpad, or the mouse.
- **Scoring**: 500 base points + up to 500 speed bonus for fast answers. Streaks of 2, 3 and 4+ correct answers in a row give **2x**, **3x** and **4x** multipliers.
- **Instant reveal**: the correct answer turns green and a wrong pick is marked red, with the fun-fact banner underneath. Auto-advance after the reveal can be turned off.
- **Lifelines (solo)**: **50/50** hides two wrong answers, **Skip** moves on without scoring or breaking your streak. One of each per round.
- **Modes**:
  - **Quick 10**: 10 random questions; beat your best score.
  - **Endless Streak**: keep answering until you miss one.
  - **Category Practice**: 10 questions from one category you pick.
  - **Online 1v1 Battle**: see below.
- **Sounds**: button clicks, countdown ticks in the last 5 seconds, experience-orb pickup on correct answers, villager "no" on wrong answers, and a level-up sound for new high scores and online wins.
- **Results screen** with score, correct count, accuracy, best streak, best score and a dot for every answer.
- **Persistent stats & high scores** in `config/ingametrivia.json`: games played, questions answered, accuracy, best Quick 10 / Endless / Practice / online scores, best Endless streak, online W/L/D and per-category accuracy.

## Online 1v1 Battles
- Works on any multiplayer server with no plugin: the mod sends ordinary `/msg` private messages that carry hidden `~itr1~` packets. Messages are rate-limited, and incoming packets are only trusted when the server's own whisper prefix names the sender.
- **Join Queue** matchmaking pairs you with another queued player who has the mod. **Find Mod Users** shows who has it.
- **Direct challenges** with an Accept/Decline banner, a toast, and clickable `[Accept]` / `[Decline]` chat buttons.
- Both players get the **same 10 questions in the same answer order** from a shared seed and the host's timer, and see the **opponent's live score** and whether they have answered.
- **End-of-match breakdown**: both scores, correct counts and a per-question grid for both players, plus **Rematch**, **Join Queue** and **Lobby** buttons.

## Commands
- `/trivia` - open In-Game Trivia
- `/trivia new` - open the menu (pick a mode to start a fresh round)
- `/trivia quick`, `/trivia endless`, `/trivia practice` - jump straight into a mode
- `/trivia online` - open the online lobby
- `/trivia queue` - join the matchmaking queue
- `/trivia challenge <player>` - challenge a player
- `/trivia accept <player>` / `/trivia decline <player>` - answer a challenge
- `/trivia settings` - open the dark settings screen

## Settings
Timer per question (10/15/20/30 s), difficulty (Mixed/Easy/Medium/Hard), sound effects, auto-advance after reveal, category filter, stats and reset. Also available from Mod Menu and toggled by Mod Hub.

## Controls
- `1`-`4` or click: answer
- `Enter` / `Space`: next question after the reveal
- `Esc`: back to the menu
- Keybinds for opening the game and settings are unbound by default.

## Install
Install Fabric Loader and Fabric API for your Minecraft version, then put the matching jar (`ingametrivia-1.0.0+mc26.3.jar` or `ingametrivia-1.0.0+mc26.4.jar`) in your `mods` folder.

## License
MIT
