# Healing Grows Plants

Healing spreads flowers and plants around you, but overgrown areas hide and speed up hostile mobs.

A Fabric gameplay challenge for Minecraft **26.3** and **26.4**, by GLCHD and Grok. Works in singleplayer and on a server that has this mod installed. Players connecting to a dedicated server should also install the mod to use its settings screen and HUD.

## How to play

Whenever you heal, temporary moss, flowers, and grass spread around you. Hostile mobs inside the overgrowth move faster and become hidden until you come close. Changed blocks and plants return to normal over time and cannot be mined for free items. Higher intensity creates more plants and faster mobs. Heal carefully: choosing where to recover determines where the next ambush zone appears.

## Controls

- /healingplants opens the dark settings screen, also available through Mod Hub, Mod Menu, or an unbound key in Options > Controls.
- Use the **Run challenge** toggle to start, pause, or resume.
- /healingplants start and /healingplants stop start and stop the challenge from the server console or as an operator.
- /healingplants status shows the challenge status.

The challenge starts stopped. Settings and progress are saved separately for each world. On a dedicated server, only operators can change the challenge settings.

## Building

Use JDK 25. Run ./gradlew build here for 26.3, or in 26.4/ for 26.4. Run ./selftest.sh for unit tests.
