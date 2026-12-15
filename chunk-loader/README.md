# Chunk Loader

Keep chunks loaded and ticking while you are far away or in another dimension, so iron farms, redstone and pearl stasis keep working. Menu: add the chunk you stand in, or every chunk in your render distance. Works in singleplayer, on a LAN world you host, and on a server that has the mod.

## Features

- Keep chunks loaded and ticking while you are far away or in another dimension, so iron farms, redstone and pearl stasis keep working.
- Menu: add the chunk you stand in, or every chunk in your render distance.
- Works in singleplayer, on a LAN world you host, and on a server that has the mod.
- Dark, clickable config menu with toggles, sliders and color pickers where the mod draws on screen
- Registers with Mod Hub and Mod Menu
- Built to be safe on multiplayer servers

## Keys and menu

| Action | Default key |
|---|---|
| Open Chunk Loader menu | Left arrow |

All keys can be rebound in Options > Controls > Key Binds. You can also open the config screen from Mod Menu or Mod Hub.

## Supported versions

- Minecraft 26.3 (project at the repo root; mod version 1.0.0)
- Minecraft 26.4 (project in the `26.4/` folder; mod version 1.0.0)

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
