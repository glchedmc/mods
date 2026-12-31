# Mobs Lay Puzzle Tiles

Hostile mobs lay marked tiles around you; step on every tile of a pattern before time runs out to clear it, or the pattern erupts.

A Fabric gameplay challenge for Minecraft **26.3** and **26.4**, by GLCHD and Grok. Works in singleplayer and on a server that has this mod installed. Players connecting to a dedicated server should also install the mod to use its settings screen and HUD.

## How to play

Nearby hostile mobs create a ring of marked tiles around you. Step on every tile before the timer ends. Completing the pattern damages and stuns nearby hostile mobs and gives experience. Unfinished tiles erupt, hurting you if you are close and speeding up hostile mobs. Eruptions do not destroy terrain, and changed natural ground is restored afterward.

## Controls

- /mobpuzzle opens the dark settings screen, also available through Mod Hub, Mod Menu, or an unbound key in Options > Controls.
- Use the **Run challenge** toggle to start, pause, or resume.
- /mobpuzzle start and /mobpuzzle stop start and stop the challenge from the server console or as an operator.
- /mobpuzzle status shows the challenge status.

The challenge starts stopped. Settings and progress are saved separately for each world. On a dedicated server, only operators can change the challenge settings.

## Building

Use JDK 25. Run ./gradlew build here for 26.3, or in 26.4/ for 26.4. Run ./selftest.sh for unit tests.
