# Mobs Freeze When Not Watched

Hostile mobs move normally only while you face them; mobs behind you creep slowly and then rush when you turn.

A Fabric gameplay challenge for Minecraft **26.3** and **26.4**, by GLCHD and Grok. Works in singleplayer and on a server that has this mod installed. Players connecting to a dedicated server should also install the mod to use its settings screen and HUD.

## How to play

Hostile mobs move while you are looking at them. When you look away, they creep slowly (or freeze, if configured) and build up a charge. A charged mob pauses and makes a heartbeat sound; when you turn back toward it, it rushes at you. Watch the colored warning particles and choose your moment to turn. Wall visibility and the direction you face both matter. Bosses behave normally.

## Controls

- /unwatchedmobs opens the dark settings screen, also available through Mod Hub, Mod Menu, or an unbound key in Options > Controls.
- Use the **Run challenge** toggle to start, pause, or resume.
- /unwatchedmobs start and /unwatchedmobs stop start and stop the challenge from the server console or as an operator.
- /unwatchedmobs status shows the challenge status.

The challenge starts stopped. Settings and progress are saved separately for each world. On a dedicated server, only operators can change the challenge settings.

## Building

Use JDK 25. Run ./gradlew build here for 26.3, or in 26.4/ for 26.4. Run ./selftest.sh for unit tests.
