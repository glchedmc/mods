# Kills Pull Nearby Mobs

Defeating a mob pulls nearby hostile mobs toward the spot, creating a chain reaction if several die close together.

A Fabric gameplay challenge for Minecraft **26.3** and **26.4**, by GLCHD and Grok. Works in singleplayer and on a server that has this mod installed. Players connecting to a dedicated server should also install the mod to use its settings screen and HUD.

## How to play

Defeating a hostile mob creates a magnet at its death location, pulling nearby hostile mobs toward it. Kill another mob near that spot within a few seconds to start a chain reaction: each link expands the pull and sends out a damaging burst. Group enemies together, but don't let the resulting crowd surround you. You can optionally make long chains pull you as well.

## Controls

- /killmagnet opens the dark settings screen, also available through Mod Hub, Mod Menu, or an unbound key in Options > Controls.
- Use the **Run challenge** toggle to start, pause, or resume.
- /killmagnet start and /killmagnet stop start and stop the challenge from the server console or as an operator.
- /killmagnet status shows the challenge status.

The challenge starts stopped. Settings and progress are saved separately for each world. On a dedicated server, only operators can change the challenge settings.

## Building

Use JDK 25. Run ./gradlew build here for 26.3, or in 26.4/ for 26.4. Run ./selftest.sh for unit tests.
