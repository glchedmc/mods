# Mobs Build Forts

Groups of hostile mobs build temporary forts that make them stronger; break the marked center block to collapse a fort and stun its defenders.

A Fabric gameplay challenge for Minecraft **26.3** and **26.4**, by GLCHD and Grok. Works in singleplayer and on a server that has this mod installed. Players connecting to a dedicated server should also install the mod to use its settings screen and HUD.

## How to play

Groups of nearby hostile mobs build temporary forts with four gates. Mobs inside a fort gain resistance and strength. Break the gold block in the center of a fort to collapse it, stun its defenders, and earn experience. Forts are temporary, occupy only empty space, and disappear when the challenge stops. Their blocks cannot be collected.

## Controls

- /mobforts opens the dark settings screen, also available through Mod Hub, Mod Menu, or an unbound key in Options > Controls.
- Use the **Run challenge** toggle to start, pause, or resume.
- /mobforts start and /mobforts stop start and stop the challenge from the server console or as an operator.
- /mobforts status shows the challenge status.

The challenge starts stopped. Settings and progress are saved separately for each world. On a dedicated server, only operators can change the challenge settings.

## Building

Use JDK 25. Run ./gradlew build here for 26.3, or in 26.4/ for 26.4. Run ./selftest.sh for unit tests.
