# Linked Mobs Challenge

Nearby hostile mobs are chained together: damage spreads along the chain, and surviving mobs become enraged when a linked mob dies.

A Fabric gameplay challenge for Minecraft **26.3** and **26.4**, by GLCHD and Grok. Works in singleplayer and on a server that has this mod installed. Players connecting to a dedicated server should also install the mod to use its settings screen and HUD.

## How to play

Nearby hostile mobs connect into visible chains. Damaging one mob sends part of that damage to every other mob in its chain, so choose who to hit carefully. When one mob dies, the remaining linked mobs become stronger and faster for a few seconds. Leading mobs far enough apart breaks their chain.

## Controls

- /linkedmobs opens the dark settings screen, also available through Mod Hub, Mod Menu, or an unbound key in Options > Controls.
- Use the **Run challenge** toggle to start, pause, or resume.
- /linkedmobs start and /linkedmobs stop start and stop the challenge from the server console or as an operator.
- /linkedmobs status shows the challenge status.

The challenge starts stopped. Settings and progress are saved separately for each world. On a dedicated server, only operators can change the challenge settings.

## Building

Use JDK 25. Run ./gradlew build here for 26.3, or in 26.4/ for 26.4. Run ./selftest.sh for unit tests.
