# Minecraft Chess

Minecraft-themed chess you can play inside the game: against the built-in AI, with a friend on the same computer, or online against other players on any server. Client-side Fabric mod for Minecraft Java 26.3 and 26.4 by GLCHD and Grok.

## Opening it
- `/chess` opens the Chess screen. `/chess stats` opens Stats & History and `/chess settings` opens the settings.
- You can also open it from Mod Hub (F8) or Mod Menu. There's an **Open Minecraft Chess** keybind under Options > Controls. It starts unbound so it doesn't clash with other mods.

## Playing
- **Play tab:** choose **vs AI** (Easy ~800, Medium ~1200, Hard ~1600), **Local 2P** or **Online**. Then pick a clock (None, Bullet 1+0, Blitz 3+2, Blitz 5+0 or Rapid 10+0) and a colour (White, Random or Black).
- To move, click a piece and then its target square, or drag it. Dots show moves and corner rings show captures. The board highlights the last move and glows red around a king in check. When a pawn promotes, a picker opens over the board.
- The side panel shows both players, their clocks, captured pieces with the material lead (+3), and a scrolling move list in algebraic notation. It also has buttons for Draw (offers a draw in AI and online games), Resign (click twice), Flip, New and Rematch.
- Hotkeys: **F** flips the board and **M** switches to the next music track.
- The mod knows the full rules. That includes pins, castling (it checks the king's path for attacks), en passant and promotion to any piece. It recognises checkmate, stalemate, the 50-move rule, threefold repetition and insufficient material.

## Online play (any server, no plugin)
- The **Players** tab lists everyone in the tab list. Players known to have the mod get a ♟ Chess tag and are listed first.
- **Challenge** sends an invite with your clock and colour. You can also type `/chess challenge <player> [none|1+0|3+2|5+0|10+0]`.
- An incoming challenge shows up as a banner, a toast and a chat line with clickable [Accept] and [Decline]. You can also type `/chess accept <player>` or `/chess decline <player>`.
- **Quick Match** invites up to 6 online players who are known to have the mod, and the first one to accept plays you. Turn on **Looking for match** to accept the next invite automatically.
- **Ping** sends one hidden whisper to check whether a player has the mod.
- Moves, clocks, draw offers, resignations and rematches are synced with hidden `/msg` whispers. Each one is throttled to one every 1.1 seconds, and the receiving mod removes them from chat. If your server uses a different private-message command, change it in Settings > Online (/msg, /w, /tell or /m).

## Stats & history
Your stats are saved in `config/minecraft_chess.json`:
- An Elo rating that starts at 1200 with K=32, plus your peak rating
- Wins, losses and draws, win rate, and current and best streak
- Your head-to-head record against each opponent
- Your last 200 games with opponent, mode, result, reason, move count, clock, Elo change and date

Online games and games vs AI are rated. Local 2-player games only go into the history.

## Music
While the Chess screen is open, **Pigstep** plays by default. It loops, follows the volume slider and stops as soon as you close the screen. To pick another track, use the ♪ button in the header or Settings > Music. The choices are Pigstep, Otherside, Creator, Creator (Music Box), Relic, Precipice, Tears, Lava Chicken, Mellohi, Chirp, Stal, Cat, Blocks, Wait, Far, Mall, Strad, Ward, 13 and Off. The music plays on the Jukebox/Note Blocks volume channel, and vanilla background music is held off while it plays.

## Looks
- **3D Board & Standing Minecraft Mobs (default, with 3D/2D toggle):** Play on a tilted 3D perspective chessboard with standing 3D blocky Minecraft mob models textured with real vanilla Minecraft mob faces, or switch to crisp 24x24 2D mode anytime using the **3D/2D** button in the top bar or Settings. White is the Overworld: Villager pawns, Iron Golem rooks, Horse knights, Evoker bishops, **Albino Dragon** queen, and a **Technoblade** crowned-pig king. Black is the Nether and mobs: Zombie, Piglin, Skeleton Horse, Witch, **Ender Dragon** queen, and a **Technoblade** crowned-pig king. Every piece stands on a side-coloured pedestal with an optional rank badge.
- **Classic pieces** are available with one click.
- **Boards:** Oak & Dark Oak, Quartz & Deepslate, Birch & Spruce, Prismarine & Blackstone.

## Building and testing
- `./gradlew build` builds the jar. Run it in this folder for 26.3 or in `26.4/` for 26.4.
- `./selftest.sh` is a plain-Java test that doesn't launch Minecraft. It checks the move generator with perft on 5 standard positions (start position to depth 4), plus pins, castling, en passant, promotion, SAN, all game endings, the AI, Elo, stats, the clock and the whisper protocol.

## Limitations
- Online play needs both players to have the mod. The server must allow private messages, and some servers block or rate-limit /msg.
- Each move travels as one whisper, so expect about a second of delay. The clocks re-sync on every move.
- The AI runs on your computer. Hard thinks for at most about 2.5 seconds per move.
