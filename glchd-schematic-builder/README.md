# GLCHD Schematic Builder

GLCHD's simple schematic mod (like Litematica, made easy). Load .litematic or .schem files from your schematics folder with one click, see a coloured ghost (missing, wrong block, correct), move / rotate / mirror it with big buttons, build floor by floor with layers, check a materials list against your inventory, and swap any block for the block you build with (stairs, slabs and walls follow) so you never see red for a block you chose. Select areas with buttons or a held tool (stick, or golden hoe when Litematica is installed), save them as .litematic, and in singleplayer or as op delete or fill them. Never places blocks for you.

## Features

- GLCHD's simple schematic mod (like Litematica, made easy).
- Load .litematic or .schem files from your schematics folder with one click, see a coloured ghost (missing, wrong block, correct), move / rotate / mirror it with big buttons, build floor by floor with layers, check a materials list against your inventory, and swap any block for the block you build with (stairs, slabs and walls follow) so you never see red for a block you chose.
- Select areas with buttons or a held tool (stick, or golden hoe when Litematica is installed), save them as .litematic, and in singleplayer or as op delete or fill them.
- Never places blocks for you.
- Dark, clickable config menu with toggles, sliders and color pickers where the mod draws on screen
- Registers with Mod Hub and Mod Menu
- Built to be safe on multiplayer servers

## Keys and menu

| Action | Default key |
|---|---|
| Open GLCHD Schematic Builder | M |
| Schematic tool: next mode (while holding it) | R |
| Smart snap: ghost follows the crosshair | Down arrow |
| Swap the block you look at to the block in your hand | Equals |

All keys can be rebound in Options > Controls > Key Binds. You can also open the config screen from Mod Menu or Mod Hub.

## Supported versions

- Minecraft 26.3 (project at the repo root; mod version 1.3.0)
- Minecraft 26.4 (project in the `26.4/` folder; mod version 1.3.0)

## Requirements

- Java 25
- [Fabric Loader](https://fabricmc.net/use/) 0.20.1 or newer
- [Fabric API](https://modrinth.com/mod/fabric-api)
- [Mod Menu](https://modrinth.com/mod/modmenu) (optional)

## Building

Requires Java 25.

```
./gradlew build
```

For 26.4, run the same command inside the `26.4/` folder. The built jar is in `build/libs/`.

Binary files are not stored in this repo (`gradle/wrapper/gradle-wrapper.jar`, the mod icon, and `libs/modmenu-api-stub.jar`). Generate the wrapper jar with `gradle wrapper` and put the missing jar(s) into `libs/` before building (the Mod Menu API stub can be replaced with the real Mod Menu jar).

## Authors

GLCHD and Grok

## License

MIT, see [LICENSE](LICENSE).
