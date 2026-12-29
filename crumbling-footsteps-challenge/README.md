# Crumbling Footsteps Challenge

Blocks beneath your feet crack after you walk over them, disappear, and later grow back. Sneaking keeps the ground stable.

A Fabric gameplay challenge for Minecraft **26.3** and **26.4**, by GLCHD and Grok. Works in singleplayer and on a server that has this mod installed. Players connecting to a dedicated server should also install the mod to use its settings screen and HUD.

## How to play

Natural ground blocks crack shortly after you step on them, then disappear and grow back later. Only natural blocks such as dirt, grass, stone, sand, netherrack, and end stone are affected. Sneak to keep the ground stable. Stopping the challenge restores the missing blocks; blocks you placed yourself are not removed.

## Controls

- /crumblingfootsteps opens the dark settings screen, also available through Mod Hub, Mod Menu, or an unbound key in Options > Controls.
- Use the **Run challenge** toggle to start, pause, or resume.
- /crumblingfootsteps start and /crumblingfootsteps stop start and stop the challenge from the server console or as an operator.
- /crumblingfootsteps status shows the challenge status.

The challenge starts stopped. Settings and progress are saved separately for each world. On a dedicated server, only operators can change the challenge settings.

## Building

Use JDK 25. Run ./gradlew build here for 26.3, or in 26.4/ for 26.4. Run ./selftest.sh for unit tests.
