# Torch Lifespan Challenge

Placed torches burn out over time, and darkness around expired torches speeds up hostile mobs.

A Fabric gameplay challenge for Minecraft **26.3** and **26.4**, by GLCHD and Grok. Works in singleplayer and on a server that has this mod installed. Players connecting to a dedicated server should also install the mod to use its settings screen and HUD.

## How to play

Every torch you place while the challenge is running starts a countdown. Smoke and colored particles warn you shortly before it burns out. Where a torch expires, a dark zone remains: hostile mobs standing in darkness there move faster. Place a new torch near the expired one to dispel that zone, or right-click a burning torch with coal or charcoal to refuel it. Torches placed before starting the challenge and naturally generated torches are not tracked. Timers pause while a torch's chunk is unloaded.

## Controls

- /torchlifespan opens the dark settings screen, also available through Mod Hub, Mod Menu, or an unbound key in Options > Controls.
- Use the **Run challenge** toggle to start, pause, or resume.
- /torchlifespan start and /torchlifespan stop start and stop the challenge from the server console or as an operator.
- /torchlifespan status shows the challenge status.

The challenge starts stopped. Settings and progress are saved separately for each world. On a dedicated server, only operators can change the challenge settings.

## Building

Use JDK 25. Run ./gradlew build here for 26.3, or in 26.4/ for 26.4. Run ./selftest.sh for unit tests.
