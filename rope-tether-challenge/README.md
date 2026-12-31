# Rope Tether Challenge With Mobs

A hostile mob periodically ties a rope to you; break the rope by running in circles around it, or it drags you closer.

A Fabric gameplay challenge for Minecraft **26.3** and **26.4**, by GLCHD and Grok. Works in singleplayer and on a server that has this mod installed. Players connecting to a dedicated server should also install the mod to use its settings screen and HUD.

## How to play

A nearby hostile mob periodically ties a visible rope to you. If you move farther away than the rope allows, the rope pulls you toward the mob. Run around the mob to wind up the rope; completing a circle breaks the rope, damages the mob, and stuns it. Sneaking reduces the pull, and defeating the mob also frees you. If you wait too long or run too far away, the rope snaps and hurts you.

## Controls

- /mobtether opens the dark settings screen, also available through Mod Hub, Mod Menu, or an unbound key in Options > Controls.
- Use the **Run challenge** toggle to start, pause, or resume.
- /mobtether start and /mobtether stop start and stop the challenge from the server console or as an operator.
- /mobtether status shows the challenge status.

The challenge starts stopped. Settings and progress are saved separately for each world. On a dedicated server, only operators can change the challenge settings.

## Building

Use JDK 25. Run ./gradlew build here for 26.3, or in 26.4/ for 26.4. Run ./selftest.sh for unit tests.
