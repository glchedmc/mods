# Rising and Falling Floors

Marked patches of terrain briefly lift and lower players and mobs in a wave pattern, with warnings before each wave.

A Fabric gameplay challenge for Minecraft **26.3** and **26.4**, by GLCHD and Grok. Works in singleplayer and on a server that has this mod installed. Players connecting to a dedicated server should also install the mod to use its settings screen and HUD.

## How to play

Every few seconds, alternating patches of ground rise and sink in an outward wave. Each wave is announced by colored outlines, and glowing or darkened terrain shows where it passes. Rising patches launch players and mobs upward; sinking patches drop players one block into natural ground and slow them down. Temporary terrain changes are saved and restored afterward, leaving constructed blocks and containers alone. Sneak to anchor yourself against waves at normal or increased strength up to 150% lift. Slow falling protects against falls from these waves by default.

## Controls

- /movingfloors opens the dark settings screen, also available through Mod Hub, Mod Menu, or an unbound key in Options > Controls.
- Use the **Run challenge** toggle to start, pause, or resume.
- /movingfloors start and /movingfloors stop start and stop the challenge from the server console or as an operator.
- /movingfloors status shows the challenge status.

The challenge starts stopped. Settings and progress are saved separately for each world. On a dedicated server, only operators can change the challenge settings.

## Building

Use JDK 25. Run ./gradlew build here for 26.3, or in 26.4/ for 26.4. Run ./selftest.sh for unit tests.
