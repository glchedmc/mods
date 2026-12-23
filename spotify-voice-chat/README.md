# Spotify Voice Chat

Play Spotify music through **Simple Voice Chat** on any server that runs Simple Voice Chat. Client-side Fabric mod for Minecraft 26.3 and 26.4. Authors: GLCHD, Grok.

Simple Voice Chat is optional: without it the game still loads normally and the screen shows "Simple Voice Chat: Not detected".

## How it works
- The mod records your computer's audio from a **loopback input device** and mixes it into your outgoing Simple Voice Chat voice (48 kHz mono, 20 ms frames) using Simple Voice Chat's `MergeClientSoundEvent`, which fires even while you are muted or not talking, so the music keeps playing while you are silent.
- On a Mac the free **BlackHole 2ch** driver is the loopback device: install it, create a Multi-Output Device (your speakers/headphones + BlackHole) in Audio MIDI Setup, select that Multi-Output Device as the Mac's sound output, then pick **BlackHole 2ch** in the mod's Voice Chat tab. On Windows use VB-Cable or Stereo Mix; on Linux use a "Monitor of ..." source. The device is auto-detected when possible.
- **Send Test Chime to VC** sends a short chime into voice chat without any loopback device, to check that transmission works.
- Spotify control: on macOS the mod talks to the Spotify desktop app (no setup). On any system you can optionally connect the Spotify Web API (Client ID + browser login, redirect URI `http://127.0.0.1:43821/callback`).

## Commands
- `/spotifyvc` or `/svc` - open the Spotify-styled player and settings screen
- `/spotifyvc toggle` - broadcast music to voice chat on/off
- `/spotifyvc play`, `/spotifyvc pause`, `/spotifyvc next`, `/spotifyvc prev`
- `/spotifyvc vol <0-200>` - music volume in voice chat
- `/spotifyvc status` - current track, voice chat state, audio device

The screen also opens from Mod Hub, Mod Menu, or an unbound key.

## Settings (config/spotify_voice_chat.json)
Broadcast on/off, audio input device, broadcast mode (Mix with Mic / Music Only), mic ducking, music volume 0-200%, auto-pause broadcast when Spotify pauses, Spotify connection mode (Auto / macOS App / Web API), Now Playing HUD (corner, only while broadcasting).

## Build
`./gradlew build` (Java 25). `./selftest.sh` runs the plain-Java self-tests. The 26.4 build is in `26.4/`.
