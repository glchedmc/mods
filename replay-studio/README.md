# Replay and Clip Studio

A client-only Fabric mod for Minecraft **26.3** and **26.4** that adds replay recording, a keyframe timeline editor
(camera + character animation), an OBS-style rolling clip buffer with auto-clips, and a gallery, one-click custom-POV photos, clip audio with Simple Voice Chat, Saturn Clips & Photo Studio handoff, and one-click publishing to social platforms.

- Mod id `replaystudio`, by GLCHD and Grok. MIT licence.
- **Client-only and server-safe:** no custom packets, nothing for the server to install. It only reads what your
  client already receives, so it works on any server (including large public ones like DonutSMP).
- Dark glass UI. Registered with Mod Menu (config button) and Mod Hub.

## Builds

| Minecraft | Source | Jar |
|---|---|---|
| 26.3 | `replay-studio/` | `replaystudio-1.4.1+mc26.3.jar` |
| 26.4 | `replay-studio/26.4/` | `replaystudio-1.4.1+mc26.4.jar` |

Needs Fabric Loader 0.20.1+ and Fabric API. ffmpeg is optional (see below).

## Features

### 1. Replay recording
- **Manual:** press the Replay key (`'`) to start or stop. **Auto-record** (off by default; turn it on in settings)
  starts a replay whenever you join a world or server and restarts it on dimension changes.
- Records, every tick: your camera, time of day, rain/thunder, and every entity within the record radius (default 96
  blocks). Entity data is position, rotation, head/body yaw, pose flags (sneak, swim, sleep, glow and similar), arm
  swing, walk animation, and the 6 held/worn items.
- Lightweight format (`.rsr`): a gzip-compressed stream of change-only records with positions relative to an origin.
  It's written on a background thread and survives a crash (a truncated file still loads).
- **Markers:** the Marker key (unbound by default) or `M` in the editor.

### 2. Timeline editor (open a replay from the gallery)
- **Camera modes:** Free (fly), Path (plays your keyframes) and POV (first-person view of any recorded player, chosen from
  a picker list).
- **Camera keyframes:** position and rotation on a Catmull-Rom/Hermite spline, plus FOV. Easing per key: Smooth, Linear,
  Ease in, Ease out, Ease in-out, Hold.
- **Tracks:** speed (time remap), time-of-day override and weather override. A "recorded time/weather" toggle keeps the
  original values instead.
- **Live preview and scrubbing**, in/out points, markers, and a zoomable/pannable timeline with draggable keys.
- **One-click camera moves:** Orbit (around the selected character, or the point you're looking at), Smooth follow,
  Dramatic slow-mo (a speed ramp) and Handheld shake.
- **Animation editor:** left-click a character in free cam to select it, then add keyframe tracks for its position,
  body/head rotation and limb poses (head, body, both arms, both legs). Tracks override the recording between their
  first and last key with an 8-tick blend in and out, and use the same easing as the camera.
- **Pose presets:** Wave, Point, Sit, Hero and Neutral drop keyframes (held for 3 s) that you can then tweak.
- **Green screen:** replaces the sky/backdrop with a solid chroma colour (green `#00B140`, blue `#0047BB`, or a custom
  colour) and turns clouds off. The optional **Hide terrain** setting skips chunk drawing so only entities/players show.
  It works in the preview and in renders.
- **9:16 guide** overlay (`G`) and a 9:16 vertical export option.
- **Render:** steps frame by frame (deterministic, not real time) at the chosen FPS. Output is MP4 via ffmpeg (libx264,
  CRF 17), or a PNG sequence. Options: half resolution and 9:16 crop. `Esc` cancels.
- Project state (keys, tracks, markers, settings) is saved next to the replay as `<name>.rsr.json`. It saves on close,
  or press `Ctrl+S`.

### 3. Rolling clip buffer (OBS-style)
- Always keeps the last **15–120 s** (default 30 s) as compressed JPEG frames. Memory is bounded by a cap (default 600 MB).
  When the cap is reached, the oldest frames drop and the clip gets shorter.
- **FPS:** 20/30/60. **Quality:** Low 480p, Medium 720p, High 1080p, Native. Optionally include the HUD and save as 9:16 vertical.
- **Save clip:** `F6`. **Manual video recording** start/stop: `F10` (streams straight to ffmpeg at a constant frame rate).
- **Auto-clips**, each with its own toggle and a shared cooldown (default 15 s). They save a few seconds after the moment
  (default 3 s) so you get the aftermath too:
  - **Kill:** an entity you hit dies, or a death message names you as the killer.
  - **Death:** you die.
  - **Big advancement:** a goal or challenge advancement toast.
  - **Rare ore:** you break diamond, emerald (both normal and deepslate) or ancient debris that you were mining.

### 4. Gallery
- `[` opens the gallery with tabs for **Clips**, **Replays**, **Renders** and **Photos**. It has a thumbnail grid, a details panel,
  Open (a replay opens in the editor), Show in folder, and Delete (click twice to confirm).

### 5. 1.3.0: photos, custom POVs, clip audio and Saturn handoff
- **One-click photo:** `F7`, `/replay photo` or `/clipstudio photo`. Optionally hides the HUD for a clean shot, can crop to 9:16, and opens a review screen to add a caption, title and category before saving (or saves instantly).
- **Custom POVs:** First-Person, Third-Person Back, Selfie (Front), Shoulder Cam, Cinematic Orbit, Top-Down, Low-Angle Hero and three saved Custom slots (right/up/forward offsets, extra yaw/pitch/roll, FOV, look-at-player). Cycle with the Next/Previous POV keys or `/replay pov <preset>`. The chosen POV applies to photos and clips.
- **Clip audio:** clips record game audio, Simple Voice Chat (when installed) and optionally your own mic. Each is saved as its own WAV stem next to the clip and mixed into the MP4 when ffmpeg is available. Per-stem volume sliders are in settings. The clip editor shows the audio waveform.
- **Saturn Clips & Photo Studio:** clips, photos and renders get a `schemaVersion: 2` sidecar JSON (`<filename>.json`) with caption, title, category, tags, POV and audio tracks, in `replaystudio/clips/`, `replaystudio/photos/` and `replaystudio/renders/`. **Send to Saturn** in the gallery and clip editor refreshes it.
- Commands: `/replay`, `/replaystudio` and `/clipstudio`, with `settings` (opens the settings screen), `photo`, `clip` and `pov <preset>` subcommands.

### 6. 1.4.0: one-click publishing, categories and music
- **One-Click Publish:** a **Publish** button in the clip editor, the photo review screen and the gallery posts a clip or photo to **Discord** (webhook or bot channel), **YouTube**, **Instagram**, **TikTok**, **X**, **Twitch**, **Bluesky**, **Reddit** and any **custom webhook**. Pick several platforms at once; uploads run in a background queue with progress and result links.
- **Categories:** one-click category chips (Highlights, PvP, Build, Funny, Cinematic, Shorts, Clutch, Other) fill in default hashtags, the YouTube category and suggested platforms. Add your own custom categories; the platforms you picked last time for each category are remembered.
- **Music track:** pick a track from `~/.saturn/music/` (shared with Saturn) and set its volume and start offset. The choice is written to the Saturn sidecar.
- **Accounts:** set up in the **Accounts** screen. Connected accounts are stored in `~/.saturn/social-accounts.json` using Saturn's shared format (`schemaVersion: 1`, `targets[]`, owner-only `0600` permissions), so an account connected in Saturn or in-game works in both. Replay Studio's own extras (custom categories, remembered platforms, media host) are kept in `~/.saturn/replaystudio-publish.json`.
- YouTube, Instagram, TikTok, X, Twitch and Reddit need a developer app client ID (and sign-in in your browser). Discord webhooks and Bluesky app passwords work without one.

### 7. 1.4.1: cleaner UI and Saturn music
- **Cleaner, smoother UI:** rounded corners are softly anti-aliased, panels and cards use thin low-contrast hairlines with a gentle top highlight and a faint shadow, and buttons, category chips and tabs are pill-shaped with clear hover and selected states.
- **Controls:** sliders have slimmer rounded tracks and round thumbs that grow on hover; off switches get a darker inset track; text fields have rounder corners.
- **Clip editor timeline:** rounded timeline bar, a soft rounded selection tint for the trimmed range, rounded trim handles with a subtle shadow, and a crisp playhead with a rounded knob. Game / Voice / Mic stem badges are pills.
- **Music:** the music picker also finds tracks in Saturn's own app-data music folder (Saturn Client and Saturn Lite, including their custom/ subfolders).
- Responsive layout, scrolling and clipping fixes for the clip editor, publish, accounts, photo review and gallery screens.

## Controls

Every key can be rebound under Options → Controls → Replay and Clip Studio. None of the defaults clash with vanilla
or with the author's other mods.

| Action | Default |
|---|---|
| Save clip (last N seconds) | `F6` |
| Start/stop video recording | `F10` |
| Take photo (custom POV) | `F7` |
| Next / previous custom POV | unbound |
| Start/stop replay recording | `'` (apostrophe) |
| Open Studio (gallery) | `[` |
| Add replay marker | unbound |
| Open settings | unbound (also available through Mod Menu / Mod Hub) |

**Editor:**

| Key | Action |
|---|---|
| Space | play / pause |
| Left / Right | step 1 s (Shift: 1 tick) |
| Home / End | jump to in / out point |
| I / O | set in / out point |
| W A S D, E / Q, Ctrl | fly, up / down, fast |
| Right-drag | look around |
| Mouse wheel (over the world) | fly speed |
| Left-click a character | select it (for tracks, orbit and follow) |
| K | add a camera keyframe |
| M | add a marker |
| Delete / Backspace | delete the selected key |
| C | cycle Free / Path / POV camera |
| P | player POV picker |
| G | 9:16 guide |
| Tab | hide the editor UI |
| R | render dialog |
| Ctrl+S | save the project |
| Timeline | wheel to zoom, Shift+wheel to pan, drag keys |
| Esc | deselect, then close (saves) |

## Where files go

Everything goes in `.minecraft/replaystudio/` (your game directory):

- `clips/`: saved clips and manual recordings (`.mp4`, or a `*_frames` folder without ffmpeg)
- `replays/`: `.rsr` replays and their `.rsr.json` editor projects
- `renders/`: editor renders (`.mp4` or a `*_png` folder)
- `photos/`: one-click custom-POV photos (`.png`) with their Saturn sidecar JSON
- `.thumbs/`: gallery thumbnails
- `ffmpeg.log`: ffmpeg output when something fails

Settings are stored in `config/replaystudio.json`.

## ffmpeg

The mod looks for ffmpeg in this order:
1. the path set in settings
2. `PATH`
3. `/opt/homebrew/bin`, `/usr/local/bin` and `/usr/bin`
4. common Windows install folders

On a Mac, install it with `brew install ffmpeg` and restart the game.

- **With ffmpeg:** clips, recordings and renders become H.264 MP4 files (yuv420p, faststart).
- **Without ffmpeg:**
  - Clips and recordings are saved as JPEG frame folders with a `MAKE-MP4.txt` containing the exact command to convert them.
  - Renders fall back to PNG frames.
  - A toast tells you this happened.

## Limitations (please read)

- **Untested in game.** Both versions compile, the mixin targets were checked against both game jars with javap, and the
  pure-Java core (splines, easing, the ring buffer, the replay format and pixel crop/scale) has 234 passing unit tests (including audio mixing and WAV writing, Saturn sidecar JSON and custom POV math).
  Nothing has been run inside Minecraft yet, so expect bugs on first launch. Mixins are non-required, so a broken hook
  turns that feature off instead of crashing the game.
- **Replays play back in place:** the terrain is the world you currently have loaded. To watch one, you must be in the
  same world and dimension, near where it was recorded. **Blocks are not recorded**, so block changes during the replay
  aren't shown.
- Recorded entities are client-side "ghost" copies. Player skins only show if that player is currently in the tab list.
- **No audio** in clips, recordings or renders.
- Capturing reads back a full-resolution frame on the render thread for every buffered frame. That costs some FPS,
  especially at Native quality and 60 FPS.
- Clip length is limited by the memory cap.
- Limb poses only apply to humanoid models (players, zombies, skeletons and similar). Elytra fall-flying poses aren't reproduced.
- Green screen: fog can tint distant terrain, and Hide terrain doesn't hide block entities (chests, signs and similar).
- Kill detection is a client-side heuristic (it can't see server-side damage attribution).
