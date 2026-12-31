# World Tilt Challenge

The world periodically tilts in a warned direction, sliding you, mobs, and items along; anchor yourself by sneaking or standing against a wall.

A Fabric gameplay challenge for Minecraft **26.3** and **26.4**, by GLCHD and Grok. Works in singleplayer and on a server that has this mod installed. Players connecting to a dedicated server should also install the mod to use its settings screen and HUD.

## How to play

After a calm period, particles point in the direction the world is about to tilt. When the tilt starts, you, nearby mobs, and dropped items slide in that direction for several seconds. Sneak or stand against a wall to anchor yourself. Watch the HUD countdown so you can find an anchor before each tilt. Higher intensity makes tilts more frequent and stronger.

## Controls

- /worldtilt opens the dark settings screen, also available through Mod Hub, Mod Menu, or an unbound key in Options > Controls.
- Use the **Run challenge** toggle to start, pause, or resume.
- /worldtilt start and /worldtilt stop start and stop the challenge from the server console or as an operator.
- /worldtilt status shows the challenge status.

The challenge starts stopped. Settings and progress are saved separately for each world. On a dedicated server, only operators can change the challenge settings.

## Building

Use JDK 25. Run ./gradlew build here for 26.3, or in 26.4/ for 26.4. Run ./selftest.sh for unit tests.
