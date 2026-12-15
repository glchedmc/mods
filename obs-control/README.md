# OBS Studio Control

Client-only Fabric mod (Minecraft 26.3 and 26.4) that controls OBS Studio from inside the game. Made for recording Minecraft history Shorts: one key clips the last two minutes, and the important moments clip themselves.

- Mod id `obs_control`, version 1.0.0, authors GLCHD and Grok
- Talks to OBS over obs-websocket v5 (built into OBS 28+) with Java's own `java.net.http.WebSocket`. No extra libraries.
- All OBS traffic and file writes run on a background thread, never on the game or render thread.

## Setup in OBS

1. In OBS open **Tools > WebSocket Server Settings**.
2. Tick **Enable WebSocket server**. Keep port 4455 (the default) and tick **Enable Authentication**.
3. Click **Show Connect Info** and copy the **Server Password**.
4. In Minecraft open the menu (Mod Hub F8 > OBS Studio Control, or Mod Menu) and paste it into **Password**. That's it: it connects by itself and reconnects quietly if OBS is closed and opened again.
5. For clipping, open OBS **Settings > Output > Replay Buffer** and tick **Enable Replay Buffer** once. The mod starts the buffer and sets its length for you.

The password is stored in `config/obs-control.json` only (plain text, like OBS's own config). Nothing else keeps it and it is never logged.

## Clipping (the main feature)

- **Clip key** (default **Backspace**) saves OBS's replay buffer. A "Clipped: Manual" toast confirms it.
- **Last 2 minutes**: on connect the mod makes sure the replay buffer is running (`StartReplayBuffer`, option on by default) and sets its length to **120 s** (slider 15 to 300 s). To change the length it stops the buffer, reads `Output/Mode`, writes `RecRBTime` with `SetProfileParameter` (`SimpleOutput` in simple mode, `AdvOut` in advanced mode), and starts the buffer again. If that fails the menu says so and tells you to set it in OBS under Settings > Output > Replay Buffer.
- **Auto-clips**: each event has its own toggle and saves the replay buffer by itself.
  - Death
  - Totem pop
  - Advancement or challenge
  - Player kill
  - Boss kill (Wither or Ender Dragon)
  - Close call: you drop to low health (limit in hearts, default 2) and are still alive 3 s later
  - Rare item pickup: netherite, elytra, totem, enchanted golden apple (moving items in menus doesn't count)
  - Near-miss fall: survive a 10+ block fall with 3 hearts or less, or clutch a 20+ block fall
- **Delay after the event** (default 5 s) so the clip includes the aftermath, and a **cooldown** (default 20 s) so a fight doesn't make ten clips. Events inside the same delay window are merged into one clip ("Death + Player kill").
- **Toast**: "Clipped: <event>". Failed clips say why, once, instead of spamming.
- **Recent clips** list in the menu with the time, event and file name. The path comes from `GetLastReplayBufferReplay`. Click a clip, or press **Open clips folder**, to open the folder (OBS has to run on the same computer).

## Keybinds

Only two are bound by default, both checked against every other mod's defaults (vanilla and all of this box's mods):

| Action | Default |
| --- | --- |
| Clip that (save replay buffer) | **Backspace** |
| Start / stop recording | **F14** (rebind on a laptop keyboard) |
| Pause / resume recording | unbound |
| Start / stop streaming | unbound |
| Next scene | unbound |
| Previous scene | unbound |
| Toggle mic mute | unbound |
| Toggle 9:16 Shorts frame | unbound |
| Open the menu | unbound (use Mod Hub F8) |

Rebind in Options > Controls > Key Binds > OBS Studio Control.

## HUD

A small **REC dot with a timer** while recording (turns amber and says PAUSED when paused), a **LIVE** indicator while streaming, and toasts. They fade and slide in. Each can be turned off, and **Move HUD elements** lets you drag them anywhere. If OBS isn't running there is no HUD noise and no chat messages: just "OBS not connected" in the menu, and one small toast if you press a key that needs OBS.

## Auto scene switching

Rules map a game situation to an OBS scene, each picked from a dropdown of the real scene names fetched from OBS: in a world, main menu, paused, inventory open, dead, Nether, End. Priority is dead, paused, inventory, Nether or End, then in a world. A situation with no scene is skipped. Optional "only while recording".

## Automation

- Record when the game launches (first time OBS is connected in the session)
- Record while in a world: start on join, stop on leave
- Hide Minecraft's HUD while recording (same as F1, restored afterwards)

## Shorts helper

**9:16 frame** overlay: a vertical frame in the middle of the screen with the outside dimmed, plus optional rule-of-thirds lines and YouTube UI zones (title at the bottom, buttons on the right). It is drawn by the game, so OBS only captures it if it captures your whole window. **Hide while recording** (on by default) removes it whenever OBS is recording.

## Files used by the Saturn launcher

All in the game's `config/` folder.

### `obs-control.json` (settings)

```json
{
  "host": "localhost",
  "port": 4455,
  "password": "",
  "autoRecordOnLaunch": false,
  "sceneRules": { "world": "", "menu": "", "paused": "", "inventory": "", "dead": "", "nether": "", "end": "" }
}
```

These keys are the contract. Any other keys in the file are the mod's own settings. The file is re-read whenever it changes on disk and every time the menu opens, so the launcher can write it while the game is closed. An empty scene name means "do nothing".

### `obs-control.status.json` (written by the mod while the game runs)

Checked about once a second and written only when the content changes (plus a heartbeat every 10 s so `updatedAt` stays fresh). Written to a temp file and renamed, so it is never half-written. Written one last time with `connected: false` when the game closes.

```json
{
  "connected": true,
  "recording": true,
  "recordingPaused": false,
  "recordTimecode": "00:01:23",
  "streaming": false,
  "replayBuffer": true,
  "currentScene": "Gameplay",
  "lastClip": { "time": "2026-12-15T21:30:00Z", "event": "Death", "path": "/Users/.../Replay 2026-12-15 16-30-05.mp4" },
  "updatedAt": "2026-12-15T21:30:12.345Z"
}
```

`lastClip` is `null` until a clip is made this session.

### `obs-control.command.json` (written by the launcher)

The mod checks twice a second, runs it, then deletes the file.

```json
{ "action": "startRecord" }
```

Actions: `startRecord`, `stopRecord`, `saveReplay`, `setScene` (with `"scene": "Name"`). Commands are ignored while OBS isn't connected.

## Building

Needs JDK 25. The Gradle wrapper jar and the icon are binary files and aren't in this repo: copy `gradle/wrapper/gradle-wrapper.jar`, `libs/modmenu-api-stub.jar` (compile-only Mod Menu stub) and `src/main/resources/assets/obs_control/icon.png` from another mod folder, then:

```
./gradlew build
```

`obs-control/` builds for 26.3; `obs-control/26.4/` is the same mod ported to 26.4. The jar ends up in `build/libs/`.
