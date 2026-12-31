# Mobs Copy Your Buildings

Hostile mobs near blocks you place copy them into temporary structures that trap you; destroy the copied structure to stun its builder.

A Fabric gameplay challenge for Minecraft **26.3** and **26.4**, by GLCHD and Grok. Works in singleplayer and on a server that has this mod installed. Players connecting to a dedicated server should also install the mod to use its settings screen and HUD.

## How to play

When you place a block near hostile mobs, a mob may copy that material into a temporary ring of walls around your marked position. A warning ring shows where the walls will appear, giving you time to move or defeat the builder. Each structure has an exit. Break any copied block to destroy the whole structure and stun its builder, or wait for it to disappear. Copied blocks cannot be collected.

## Controls

- /mobbuildingcopies opens the dark settings screen, also available through Mod Hub, Mod Menu, or an unbound key in Options > Controls.
- Use the **Run challenge** toggle to start, pause, or resume.
- /mobbuildingcopies start and /mobbuildingcopies stop start and stop the challenge from the server console or as an operator.
- /mobbuildingcopies status shows the challenge status.

The challenge starts stopped. Settings and progress are saved separately for each world. On a dedicated server, only operators can change the challenge settings.

## Building

Use JDK 25. Run ./gradlew build here for 26.3, or in 26.4/ for 26.4. Run ./selftest.sh for unit tests.
