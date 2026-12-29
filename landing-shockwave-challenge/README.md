# Landing Shockwave Challenge

Every landing sends out a shockwave that pushes nearby mobs and items, with stronger waves after bigger falls.

A Fabric gameplay challenge for Minecraft **26.3** and **26.4**, by GLCHD and Grok. Works in singleplayer and on a server that has this mod installed. Players connecting to a dedicated server should also install the mod to use its settings screen and HUD.

## How to play

Every jump and fall creates an expanding shockwave when you land. The wave knocks back mobs and scatters dropped items, and bigger falls create wider, stronger waves. Sneak to soften falls under 4 blocks. A big landing also alerts nearby hostile mobs, so use the wave carefully in a fight.

## Controls

- /landingshockwaves opens the dark settings screen, also available through Mod Hub, Mod Menu, or an unbound key in Options > Controls.
- Use the **Run challenge** toggle to start, pause, or resume.
- /landingshockwaves start and /landingshockwaves stop start and stop the challenge from the server console or as an operator.
- /landingshockwaves status shows the challenge status.

The challenge starts stopped. Settings and progress are saved separately for each world. On a dedicated server, only operators can change the challenge settings.

## Building

Use JDK 25. Run ./gradlew build here for 26.3, or in 26.4/ for 26.4. Run ./selftest.sh for unit tests.
