# Holiday Music Player

Cozy client-side holiday music box. Client-side Fabric mod for Minecraft Java 26.3 and 26.4 by GLCHD and Grok.

## Songs

Five traditional holiday melodies, played with Minecraft's own note-block sounds (bell, chime, harp and bass), so no audio files are bundled and it works on any server:

1. Jingle Bells
2. We Wish You a Merry Christmas
3. Silent Night
4. Deck the Halls
5. Carol of the Bells

## Controls

Play/Pause, Next/Previous, Stop, Loop Playlist / Loop Single / Shuffle, Volume (0-100%), Tempo (0.75x-1.5x), Instrument style (Bell & Chime, Music Box Harp, Full Cozy Ensemble), Bass line, and Suppress vanilla music while playing.

## Now Playing HUD

A small dark-glass corner badge with the song title, play/pause state, animated note bars and a progress line. Toggle, corner, offsets, scale and accent color are adjustable.

## Commands

- `/holidaymusic` or `/hmusic`: opens the player and settings screen
- `/holidaymusic play`, `pause`, `stop`, `next`, `prev`
- `/holidaymusic vol <0-100>`
- `/holidaymusic song <1-5>`

The screen is also available from Mod Hub and Mod Menu, or bind "Open Holiday Music Player" in Options > Controls (unbound by default). Settings are saved to `config/holiday_music_player.json`.

## Building

`./gradlew build` (26.3 at the root, 26.4 in `26.4/`). `./selftest.sh` runs the plain-Java self-test.
