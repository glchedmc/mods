# Discord Voice Chat Switcher

Stay on a Discord call and use Simple Voice Chat at the same time, and pick which mic you talk on with one key: **Discord**, **Voice Chat**, **Both** or **Muted**. Client-only Fabric mod for Minecraft **26.3** and **26.4**. Simple Voice Chat is optional; Discord switching still works without it.

- Mod id `discordvc`, by GLCHD and Grok. MIT licence.
- Client-only and server-safe: it only changes your own mic mute state locally.
- Dark clickable settings screen. Registered with Mod Menu and Mod Hub.

## Builds

| Minecraft | Source | Jar |
|---|---|---|
| 26.3 | `discord-voice-switcher/` | `discord-voice-switcher-1.0.0+mc26.3.jar` |
| 26.4 | `discord-voice-switcher/26.4/` | `discord-voice-switcher-1.0.0+mc26.4.jar` |

## Features

- **One-key mic switching.** Discord only, Voice Chat only, Both, or Muted. Switching mutes or unmutes your Discord mic and your Simple Voice Chat mic together, so one side doesn't override the other.
- **Push to switch** (hold, unbound by default) temporarily switches to the other mic, or to a chosen mode, and switches back when released.
- **Direct keys** for Discord only, Voice Chat only, and Quick mute (mutes both, press again to go back), all unbound by default.
- **HUD pill** showing the active mic mode, Discord call status, who is speaking in Discord, and input/output level meters. Corner, offsets, and accent color are adjustable.
- **Discord audio controls** (with Discord RPC): Discord input volume (0–100%), output volume (0–200%), deafen, and cycling the Discord input/output device. Input and output tests are in the settings screen.
- **Start mode:** remember the last used mode, or always start in a chosen mode.
- Settings are saved in `config/discord-voice-switcher.json`.

## Simple Voice Chat and ducking

The mod hooks into Simple Voice Chat as a plugin. When the Voice Chat mic is switched off, it mutes Simple Voice Chat and can also silence outgoing voice frames.

Ducking keeps the two calls from talking over each other:

- **Lower Discord when VC talks** (on by default): turns Discord's output down while someone talks in Simple Voice Chat.
- **Lower VC when Discord talks** (off by default): turns Simple Voice Chat down while someone talks in Discord.
- **Duck amount** (default 60%) and **duck hold** (default 600 ms after speech stops). Volume fades smoothly.

## Commands

`/discordvc` and `/dvc` do the same thing.

| Command | What it does |
|---|---|
| `/discordvc` or `/dvc` | Open the settings screen |
| `/dvc switch` | Cycle to the next mic mode |
| `/dvc discord` | Talk on Discord only |
| `/dvc vc` | Talk on Voice Chat only |
| `/dvc both` | Talk on both |
| `/dvc mute` | Mute both mics |
| `/dvc mode <discord\|vc\|both\|muted>` | Set a mode by name |
| `/dvc status` | Show the current mode, Discord connection, and Simple Voice Chat status |

## Keybinds

| Action | Default key |
|---|---|
| Switch mic (Discord → Voice Chat → Both → Muted) | `V` |
| Push to switch mic (hold) | unbound |
| Talk on Discord only | unbound |
| Talk on Voice Chat only | unbound |
| Quick mute (both mics) | unbound |
| Open settings | unbound |

Rebind them in Options > Controls > Key Binds > Discord Voice Chat Switcher. "Cycle key includes Muted" can be turned off so `V` cycles only Discord, Voice Chat, and Both.

## Discord setup

**Zero setup (hotkey fallback).** Leave the Discord app fields empty. The mod presses Discord's own mute keybind for you:

1. In Discord, go to Settings > Keybinds and add a **Toggle Mute** keybind (for example `Ctrl+Shift+M`), and optionally **Toggle Deafen**.
2. In `/discordvc` > Discord Setup, type the same combo in **Discord mute hotkey (fallback)** (and the deafen hotkey if you set one).
3. If the mod's idea of Discord's mute state gets out of sync, use **Discord is muted now** / **Discord is live now**.

On macOS the game needs Accessibility permission to send keystrokes. Without RPC, Discord output volume can be changed through the system mixer on Windows and Linux; on macOS it needs RPC.

**Full control (Discord RPC).** This enables mute, deafen, volumes, devices, and who's speaking:

1. Create an application at [discord.com/developers/applications](https://discord.com/developers/applications) and enable RPC for it.
2. Copy its **Client ID** and **Client Secret** from the OAuth2 page into the Discord Setup section. They are kept only in your local config file.
3. Click **Authorize Discord**, then click **Authorize** in the prompt Discord shows.

**Discord control** can be Auto (RPC when connected and authorized, otherwise the hotkey), RPC, or Hotkey.

## Requirements

- Java 25
- Fabric Loader 0.20.1 or newer
- Fabric API
- [Simple Voice Chat](https://modrinth.com/plugin/simple-voice-chat) 2.6.0 or newer (optional)
- Mod Menu (optional)
- The Discord desktop app

## Building

Requires Java 25.

```
./gradlew build
```

For 26.4, run the same command inside the `26.4/` folder. The built jar is in `build/libs/`.

## Authors

GLCHD and Grok

## License

MIT, see [LICENSE](LICENSE).
