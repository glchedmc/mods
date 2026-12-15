# Chest ESP

Draws colored box outlines around chests, trapped chests, ender chests, barrels, and shulker boxes through walls, using only storage the client already has loaded. Toggle with a keybind (default F9). Search radius is configurable (default 48 blocks).

## Features

- Draws colored box outlines around chests, trapped chests, ender chests, barrels, and shulker boxes through walls, using only storage the client already has loaded.
- Toggle with a keybind (default F9).
- Search radius is configurable (default 48 blocks).
- Dark, clickable config menu with toggles, sliders and color pickers where the mod draws on screen
- Registers with Mod Hub and Mod Menu
- Built to be safe on multiplayer servers

## Keys and menu

Open the config screen from Mod Menu or Mod Hub. Any keys the mod adds can be rebound in Options > Controls > Key Binds.

## Supported versions

- Minecraft 26.3 (project at the repo root; mod version 1.1.2)
- Minecraft 26.4 (project in the `26.4/` folder; mod version 1.1.2)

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
