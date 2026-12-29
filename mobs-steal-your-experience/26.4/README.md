# Mobs Steal Your Experience

Hostile mobs absorb nearby experience orbs and level up; killing them returns the experience.

A Fabric gameplay challenge for Minecraft **26.3** and **26.4**, by GLCHD and Grok. Works in singleplayer and on a server that has this mod installed. Players connecting to a dedicated server should also install the mod to use its settings screen and HUD.

## How to play

Race hostile mobs to collect experience. Nearby hostile mobs pull experience orbs toward themselves, and mobs that hit you steal a little of your own experience. Each stolen point levels them up, making them tougher and stronger, as shown by their name. Kill a mob to recover all the experience it stole. Returned experience is protected from being stolen again. Turn off direct stealing in the settings if you only want mobs to compete for dropped experience.

## Controls

- /mobstealingxp opens the dark settings screen, also available through Mod Hub, Mod Menu, or an unbound key in Options > Controls.
- Use the **Run challenge** toggle to start, pause, or resume.
- /mobstealingxp start and /mobstealingxp stop start and stop the challenge from the server console or as an operator.
- /mobstealingxp status shows the challenge status.

The challenge starts stopped. Settings and progress are saved separately for each world. On a dedicated server, only operators can change the challenge settings.

## Building

Use JDK 25. Run ./gradlew build here for 26.3, or in 26.4/ for 26.4. Run ./selftest.sh for unit tests.
