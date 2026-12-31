# Animals Follow You in a Train

Walking near animals adds them to a growing train behind you; the train powers you up, but sharp turns and hostile attacks break it apart.

A Fabric gameplay challenge for Minecraft **26.3** and **26.4**, by GLCHD and Grok. Works in singleplayer and on a server that has this mod installed. Players connecting to a dedicated server should also install the mod to use its settings screen and HUD.

## How to play

Walk near untamed wild animals to make them join a train behind you. Each animal makes you a little faster. Three animals give resistance, four push away nearby hostile mobs, and five slowly heal you. Turning sharply makes the last animal leave, and hostile attacks break part of the train. Sneak while turning sharply to keep the train together. Animals are released when the challenge stops.

## Controls

- /animaltrain opens the dark settings screen, also available through Mod Hub, Mod Menu, or an unbound key in Options > Controls.
- Use the **Run challenge** toggle to start, pause, or resume.
- /animaltrain start and /animaltrain stop start and stop the challenge from the server console or as an operator.
- /animaltrain status shows the challenge status.

The challenge starts stopped. Settings and progress are saved separately for each world. On a dedicated server, only operators can change the challenge settings.

## Building

Use JDK 25. Run ./gradlew build here for 26.3, or in 26.4/ for 26.4. Run ./selftest.sh for unit tests.
