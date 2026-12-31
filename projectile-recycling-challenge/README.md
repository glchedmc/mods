# Catch and Return Projectiles

Sneaking just as a hostile projectile reaches you catches it; your next attack fires all caught projectiles back at mobs.

A Fabric gameplay challenge for Minecraft **26.3** and **26.4**, by GLCHD and Grok. Works in singleplayer and on a server that has this mod installed. Players connecting to a dedicated server should also install the mod to use its settings screen and HUD.

## How to play

Hostile projectiles such as arrows and fireballs fly toward you. Sneak just as one gets close to catch it; caught projectiles are shown orbiting above your head. Your next attack on a hostile mob fires every caught projectile back, damaging nearby hostile mobs. If you are not sneaking when a projectile arrives, it hits you normally.

## Controls

- /catchprojectiles opens the dark settings screen, also available through Mod Hub, Mod Menu, or an unbound key in Options > Controls.
- Use the **Run challenge** toggle to start, pause, or resume.
- /catchprojectiles start and /catchprojectiles stop start and stop the challenge from the server console or as an operator.
- /catchprojectiles status shows the challenge status.

The challenge starts stopped. Settings and progress are saved separately for each world. On a dedicated server, only operators can change the challenge settings.

## Building

Use JDK 25. Run ./gradlew build here for 26.3, or in 26.4/ for 26.4. Run ./selftest.sh for unit tests.
