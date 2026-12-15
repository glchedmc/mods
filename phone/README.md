# Phone

An iPhone-style phone for Minecraft. Press G: lock screen, home screen, Messages, FaceTime, Contacts, Camera, Photos, Clock, Calculator and Settings. Text and call friends who also have the mod, on any server, no server mod needed. Friends only.

## Features

- An iPhone-style phone for Minecraft.
- Press G: lock screen, home screen, Messages, FaceTime, Contacts, Camera, Photos, Clock, Calculator and Settings.
- Text and call friends who also have the mod, on any server, no server mod needed.
- Friends only.
- Dark, clickable config menu with toggles, sliders and color pickers where the mod draws on screen
- Registers with Mod Hub and Mod Menu
- Built to be safe on multiplayer servers

## Keys and menu

| Action | Default key |
|---|---|
| Open Phone | G |

All keys can be rebound in Options > Controls > Key Binds. You can also open the config screen from Mod Menu or Mod Hub.

## Supported versions

- Minecraft 26.3 (project at the repo root; mod version 1.1.0)
- Minecraft 26.4 (project in the `26.4/` folder; mod version 1.1.0)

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

## Held mode (1.2.x)

- G raises the phone in the bottom-left of the screen, always in the same spot, and you keep walking, looking and using your main hand.
- Hold Left Alt (configurable) to free the cursor and tap the phone. Enter gives full typing focus, arrow keys navigate, Esc returns to walking, G lowers the phone.
- Calls and the live camera keep running when the phone is lowered, shown as a small call bubble.
- Selfie and FaceTime use a real second world camera. Settings: full-screen phone instead of held, and an optional walking bob (off by default).
