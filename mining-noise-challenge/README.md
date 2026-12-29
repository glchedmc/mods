# Mining Noise Challenge

Mining, sprinting, and fighting create noise that draws nearby hostile mobs toward your location. Sneaking reduces noise.

A Fabric gameplay challenge for Minecraft **26.3** and **26.4**, by GLCHD and Grok. Works in singleplayer and on a server that has this mod installed. Players connecting to a dedicated server should also install the mod to use its settings screen and HUD.

## How to play

Breaking blocks, sprinting, jumping, and fighting raise your noise meter. Once you pass the alert threshold, hostile mobs investigate the last place you made noise. Sneaking makes every action much quieter. If the meter fills completely, an extra hostile mob can appear nearby. Noise fades when you stop making it.

## Controls

- /miningnoise opens the dark settings screen, also available through Mod Hub, Mod Menu, or an unbound key in Options > Controls.
- Use the **Run challenge** toggle to start, pause, or resume.
- /miningnoise start and /miningnoise stop start and stop the challenge from the server console or as an operator.
- /miningnoise status shows the challenge status.

The challenge starts stopped. Settings and progress are saved separately for each world. On a dedicated server, only operators can change the challenge settings.

## Building

Use JDK 25. Run ./gradlew build here for 26.3, or in 26.4/ for 26.4. Run ./selftest.sh for unit tests.
