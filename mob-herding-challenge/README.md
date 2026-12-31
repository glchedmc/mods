# Mobs Gather Around Resources

Hostile mobs gather around placed crafting tables, furnaces, and other workstations, forcing you to defend your workspace.

A Fabric gameplay challenge for Minecraft **26.3** and **26.4**, by GLCHD and Grok. Works in singleplayer and on a server that has this mod installed. Players connecting to a dedicated server should also install the mod to use its settings screen and HUD.

## How to play

Placing a crafting table, furnace, anvil, enchanting table, or another workstation attracts nearby hostile mobs after a short warning. Using an existing workstation activates it too. Hostile mobs gather around the marked station, so build defenses or fight them off. Defeating mobs while defending your workstation grants haste. Each station attracts mobs for 20 minutes by default. Stations persist when you pause the challenge; resetting the challenge forgets them.

## Controls

- /mobgathering opens the dark settings screen, also available through Mod Hub, Mod Menu, or an unbound key in Options > Controls.
- Use the **Run challenge** toggle to start, pause, or resume.
- /mobgathering start and /mobgathering stop start and stop the challenge from the server console or as an operator.
- /mobgathering status shows the challenge status.

The challenge starts stopped. Settings and progress are saved separately for each world. On a dedicated server, only operators can change the challenge settings.

## Building

Use JDK 25. Run ./gradlew build here for 26.3, or in 26.4/ for 26.4. Run ./selftest.sh for unit tests.
