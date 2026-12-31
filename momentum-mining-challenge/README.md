# Momentum Mining Challenge

Running builds momentum that makes mining and attacks faster; stopping suddenly releases the leftover momentum as a gust.

A Fabric gameplay challenge for Minecraft **26.3** and **26.4**, by GLCHD and Grok. Works in singleplayer and on a server that has this mod installed. Players connecting to a dedicated server should also install the mod to use its settings screen and HUD.

## How to play

Running builds momentum, which makes you mine and attack faster. Stop suddenly to release the stored momentum as a gust that damages and pushes away nearby hostile mobs. Releasing a very large gust also pushes you backward. Slow to a walk to lose momentum gradually without releasing a gust.

## Controls

- /momentummining opens the dark settings screen, also available through Mod Hub, Mod Menu, or an unbound key in Options > Controls.
- Use the **Run challenge** toggle to start, pause, or resume.
- /momentummining start and /momentummining stop start and stop the challenge from the server console or as an operator.
- /momentummining status shows the challenge status.

The challenge starts stopped. Settings and progress are saved separately for each world. On a dedicated server, only operators can change the challenge settings.

## Building

Use JDK 25. Run ./gradlew build here for 26.3, or in 26.4/ for 26.4. Run ./selftest.sh for unit tests.
