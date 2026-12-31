# Mobs Plant Monster Seeds

Hostile mobs plant seeds that hatch into new monsters; destroy the seeds before they hatch to get supplies instead.

A Fabric gameplay challenge for Minecraft **26.3** and **26.4**, by GLCHD and Grok. Works in singleplayer and on a server that has this mod installed. Players connecting to a dedicated server should also install the mod to use its settings screen and HUD.

## How to play

Nearby hostile mobs plant moss seeds on the ground. Break a seed before it hatches to receive experience; every third seed you destroy gives bread. Seeds change particle color shortly before hatching. If a seed hatches, a hostile monster appears. The number of monsters spawned by this challenge is limited. Seed blocks are temporary and cannot be collected.

## Controls

- /mobseeds opens the dark settings screen, also available through Mod Hub, Mod Menu, or an unbound key in Options > Controls.
- Use the **Run challenge** toggle to start, pause, or resume.
- /mobseeds start and /mobseeds stop start and stop the challenge from the server console or as an operator.
- /mobseeds status shows the challenge status.

The challenge starts stopped. Settings and progress are saved separately for each world. On a dedicated server, only operators can change the challenge settings.

## Building

Use JDK 25. Run ./gradlew build here for 26.3, or in 26.4/ for 26.4. Run ./selftest.sh for unit tests.
