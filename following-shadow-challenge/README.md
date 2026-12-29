# Following Shadow Challenge

A visible shadow retraces your recent path and hurts you if it catches you. Killing mobs pushes the shadow farther back.

A Fabric gameplay challenge for Minecraft **26.3** and **26.4**, by GLCHD and Grok. Works in singleplayer and on a server that has this mod installed. Players connecting to a dedicated server should also install the mod to use its settings screen and HUD.

## How to play

Your shadow replays the exact route you took a few seconds earlier. If it catches you, it damages and slows you, then restarts. Keep moving and avoid circling back into it. Defeating a hostile mob makes your current shadow disappear and restart. The shadow follows more closely in the Nether and the End.

## Controls

- /shadowchallenge opens the dark settings screen, also available through Mod Hub, Mod Menu, or an unbound key in Options > Controls.
- Use the **Run challenge** toggle to start, pause, or resume.
- /shadowchallenge start and /shadowchallenge stop start and stop the challenge from the server console or as an operator.
- /shadowchallenge status shows the challenge status.

The challenge starts stopped. Settings and progress are saved separately for each world. On a dedicated server, only operators can change the challenge settings.

## Building

Use JDK 25. Run ./gradlew build here for 26.3, or in 26.4/ for 26.4. Run ./selftest.sh for unit tests.
