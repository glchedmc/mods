# Mobs Steal Your Movement

Hostile mobs that hit you steal some of your speed and jump strength; defeat those mobs or land a charged hit to take it back.

A Fabric gameplay challenge for Minecraft **26.3** and **26.4**, by GLCHD and Grok. Works in singleplayer and on a server that has this mod installed. Players connecting to a dedicated server should also install the mod to use its settings screen and HUD.

## How to play

Hostile mobs that damage you steal some of your movement speed and jumping strength, making themselves faster. The thief is marked by a particle line above it. Defeat the thief to recover your movement, or hit it while falling to take the movement back. Stolen movement also returns automatically after a while.

## Controls

- /mobstealmovement opens the dark settings screen, also available through Mod Hub, Mod Menu, or an unbound key in Options > Controls.
- Use the **Run challenge** toggle to start, pause, or resume.
- /mobstealmovement start and /mobstealmovement stop start and stop the challenge from the server console or as an operator.
- /mobstealmovement status shows the challenge status.

The challenge starts stopped. Settings and progress are saved separately for each world. On a dedicated server, only operators can change the challenge settings.

## Building

Use JDK 25. Run ./gradlew build here for 26.3, or in 26.4/ for 26.4. Run ./selftest.sh for unit tests.
