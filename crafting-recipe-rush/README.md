# Crafting Recipe Rush

Client-only Fabric mod for Minecraft 26.3 and 26.4 by **GLCHD** & **Grok**.

A speed-crafting minigame: a target item appears and you rebuild its vanilla crafting recipe on a 3×3 crafting grid as fast as you can. The mod detects a correct recipe instantly, using real crafting-table rules (recipes can sit anywhere in the grid, mirrored recipes count, shapeless recipes ignore arrangement, and material variants like any planks work).

## Features
- **105 vanilla recipes** (41 Easy, 38 Medium, 26 Hard), each checked against the real Minecraft recipe files, shown with real vanilla item icons and names.
- **Modes**
  - **60s Speedrun** — craft as many recipes as you can in 60 seconds.
  - **Endless Streak** — 3 lives, 15 seconds per recipe; a timeout or skip costs a life.
  - **Hardcore** — Endless rules with Hard recipes only.
  - **Online 1v1 Race** — both players get the same recipes in the same order from a shared seed. First to 10 wins, otherwise the most crafted after 90 seconds wins.
- **Online play on any server** through hidden private messages (`/msg`), no plugins needed: **Join Queue** matchmaking, **Find Users** to see who has the mod, direct challenges with Accept/Decline, live opponent progress and Rematch.
- **Crafting controls**: click or press `1`–`9` to pick an ingredient, left-click or drag to place it, right-click to clear a slot, `C` clears the grid, `Tab` skips.
- Green flash and vanilla sound effects when a recipe is crafted; hover tooltips on every item.
- Medium and Hard recipes add a few extra wrong ingredients to the palette (can be turned off).
- Optional ingredient hints show a small ghost of the recipe layout.
- Dark clickable settings screen with best scores, streaks and online record saved in `config/reciperush.json`.
- Mod Menu and Mod Hub (F8) support.

## Commands
- `/reciperush` — open Crafting Recipe Rush
- `/reciperush new` — open and start fresh
- `/reciperush online` — open the Online 1v1 Race lobby
- `/reciperush queue` — join the matchmaking queue
- `/reciperush challenge <player>` — challenge a player
- `/reciperush accept <player>` / `/reciperush decline <player>` — answer a challenge
- `/reciperush settings` — open the settings screen

## Install
Requires Fabric Loader 0.20.1+ and Fabric API. Put the jar matching your Minecraft version in your `mods` folder.
