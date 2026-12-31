# Changing Travel Direction

A compass direction changes periodically; moving with it gives speed, while moving against it drains stamina.

A Fabric gameplay challenge for Minecraft **26.3** and **26.4**, by GLCHD and Grok. Works in singleplayer and on a server that has this mod installed. Players connecting to a dedicated server should also install the mod to use its settings screen and HUD.

## How to play

A visible wind changes compass direction throughout the game, with the next direction shown in your HUD. Travel with the wind to move faster and recover stamina. Travel against it to drain stamina; sneaking reduces that drain. Moving sideways or standing still also restores stamina. If stamina reaches zero, you slow down until it recovers to 30%. Plan expeditions and return trips around the changing wind, from your first night to the End.

## Controls

- /traveldirection opens the dark settings screen, also available through Mod Hub, Mod Menu, or an unbound key in Options > Controls.
- Use the **Run challenge** toggle to start, pause, or resume.
- /traveldirection start and /traveldirection stop start and stop the challenge from the server console or as an operator.
- /traveldirection status shows the challenge status.

The challenge starts stopped. Settings and progress are saved separately for each world. On a dedicated server, only operators can change the challenge settings.

## Building

Use JDK 25. Run ./gradlew build here for 26.3, or in 26.4/ for 26.4. Run ./selftest.sh for unit tests.
