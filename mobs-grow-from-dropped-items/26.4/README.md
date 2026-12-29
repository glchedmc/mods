# Mobs Grow From Dropped Items

Hostile mobs absorb nearby dropped items and grow bigger and stronger. Defeat them to get every absorbed item back.

A Fabric gameplay challenge for Minecraft **26.3** and **26.4**, by GLCHD and Grok. Works in singleplayer and on a server that has this mod installed. Players connecting to a dedicated server should also install the mod to use its settings screen and HUD.

## How to play

Hostile mobs absorb nearby dropped items, grow larger, and gain health and attack damage. Defeat a grown mob to recover every item it absorbed. Stored items are saved with the world. By default, stopping the challenge returns the items held by loaded mobs.

## Controls

- /growingmobs opens the dark settings screen, also available through Mod Hub, Mod Menu, or an unbound key in Options > Controls.
- Use the **Run challenge** toggle to start, pause, or resume.
- /growingmobs start and /growingmobs stop start and stop the challenge from the server console or as an operator.
- /growingmobs status shows the challenge status.

The challenge starts stopped. Settings and progress are saved separately for each world. On a dedicated server, only operators can change the challenge settings.

## Building

Use JDK 25. Run ./gradlew build here for 26.3, or in 26.4/ for 26.4. Run ./selftest.sh for unit tests.
