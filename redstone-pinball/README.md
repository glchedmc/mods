# Redstone Pinball

Client-only Fabric mod for Minecraft 26.3 and 26.4 by **GLCHD** & **Grok**.

An arcade pinball cabinet inside Minecraft, drawn as a dark redstone-themed playfield with an LED scoreboard.

## Features
- **Full pinball table** with sub-stepped physics (240 Hz): walls and guides, glowing redstone pop bumpers, piston slingshots, Creeper drop targets, a Nether Portal spinner, three rollover lanes, inlanes/outlanes, a spring plunger and two flippers.
- **Scoring**: bumpers 100, slingshots 10, drop targets 250, lanes 500, spinner 100 per spin. Lighting all three rollover lanes raises the multiplier (1x, 2x, 3x, 5x, 8x).
- **Multiball**: knocking down all four Creeper drop targets starts 2-ball multiball (3-ball the next time).
- **Kickback** in the left outlane saves the ball once per lighting; an 8-second ball save protects each new ball.
- **3 balls per game**, nudging with tilt warnings (three nudges tilt the table), anti-stuck safety kick.
- **Combo counter** for quick scoring streaks, floating score popups and vanilla sound effects.
- **LED scoreboard** showing score, ball, multiplier, combo and tilt warnings, plus high score, targets, Kickback and multiball lamps.
- **High scores and stats** saved in `config/redstonepinball.json` (top 5 scores, games played, best combo, best multiball, online record).
- **Online 1v1 Score Battle** on any server through hidden private messages (`/msg`), no plugins needed: **Join Queue** matchmaking, **Find Users**, direct challenges with Accept/Decline, shared seed, live opponent score and ball, finish and winner comparison, and Rematch.
- Dark clickable settings screen. Mod Menu and Mod Hub support.

## Controls
- **Space** or **Down**: hold to pull the plunger, release to launch (clicking the table also launches).
- **A** / **Left arrow** / **Left Shift**: left flipper.
- **D** / **Right arrow** / **Right Shift**: right flipper.
- **W** / **Up**: nudge the table.
- **P**: pause. **Enter**: play again after game over.

## Commands
- `/pinball` — open Redstone Pinball
- `/pinball new` — start a fresh game
- `/pinball online` — open the Online 1v1 Score Battle lobby
- `/pinball queue` — join the matchmaking queue
- `/pinball challenge <player>` — challenge a player
- `/pinball accept <player>` / `/pinball decline <player>` — answer a challenge
- `/pinball settings` — open the settings screen

## Install
Requires Fabric Loader 0.20.1+ and Fabric API. Put the jar matching your Minecraft version in your `mods` folder.

Self-test (plain Java, no Minecraft launch): `./selftest.sh`
