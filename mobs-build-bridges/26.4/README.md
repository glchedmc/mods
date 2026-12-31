# Mobs Build Paths Toward You

Hostile mobs build temporary bridges over small gaps and remove them afterward to keep chasing you.

A Fabric gameplay challenge for Minecraft **26.3** and **26.4**, by GLCHD and Grok. Works in singleplayer and on a server that has this mod installed. Players connecting to a dedicated server should also install the mod to use its settings screen and HUD.

## How to play

Hostile mobs build temporary wooden bridges across small gaps to reach you. A mob crosses its bridge, and the bridge disappears shortly after it reaches the other side, dies, or runs out of time. Wider gaps remain safe barriers. Bridges are also removed when the challenge stops and cannot be mined into free blocks. Bosses and mobs that float are excluded.

## Controls

- /pathbuildingmobs opens the dark settings screen, also available through Mod Hub, Mod Menu, or an unbound key in Options > Controls.
- Use the **Run challenge** toggle to start, pause, or resume.
- /pathbuildingmobs start and /pathbuildingmobs stop start and stop the challenge from the server console or as an operator.
- /pathbuildingmobs status shows the challenge status.

The challenge starts stopped. Settings and progress are saved separately for each world. On a dedicated server, only operators can change the challenge settings.

## Building

Use JDK 25. Run ./gradlew build here for 26.3, or in 26.4/ for 26.4. Run ./selftest.sh for unit tests.
