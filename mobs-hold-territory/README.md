# Mobs Claim Territory

Hostile mobs plant flags and claim areas; stand inside a claimed area to recapture it and gain a temporary power boost.

A Fabric gameplay challenge for Minecraft **26.3** and **26.4**, by GLCHD and Grok. Works in singleplayer and on a server that has this mod installed. Players connecting to a dedicated server should also install the mod to use its settings screen and HUD.

## How to play

Nearby hostile mobs plant temporary flags and claim the surrounding territory. Hostile mobs inside their own territory gain resistance and slowly heal. Stand inside a claimed area to recapture it; progress decreases if you leave. Recapturing an area gives you speed and strength and drives mobs away. Flags are temporary and disappear when the challenge stops.

## Controls

- /mobterritory opens the dark settings screen, also available through Mod Hub, Mod Menu, or an unbound key in Options > Controls.
- Use the **Run challenge** toggle to start, pause, or resume.
- /mobterritory start and /mobterritory stop start and stop the challenge from the server console or as an operator.
- /mobterritory status shows the challenge status.

The challenge starts stopped. Settings and progress are saved separately for each world. On a dedicated server, only operators can change the challenge settings.

## Building

Use JDK 25. Run ./gradlew build here for 26.3, or in 26.4/ for 26.4. Run ./selftest.sh for unit tests.
