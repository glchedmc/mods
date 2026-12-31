# Color Cycle Challenge

A cycle highlights one block color; breaking or standing on that color gives a benefit, while breaking its opposite color causes trouble.

A Fabric gameplay challenge for Minecraft **26.3** and **26.4**, by GLCHD and Grok. Works in singleplayer and on a server that has this mod installed. Players connecting to a dedicated server should also install the mod to use its settings screen and HUD.

## How to play

The world cycles through eight colors, shown in your HUD and by particles around your feet. Standing on the active color makes you faster. Breaking a block of the active color grants haste and absorption. Breaking a block of its opposite color hurts you and attracts nearby hostile mobs; this penalty occurs at most once every two seconds. Choose your mining paths and create colored routes to take advantage of each cycle.

## Controls

- /colorcycle opens the dark settings screen, also available through Mod Hub, Mod Menu, or an unbound key in Options > Controls.
- Use the **Run challenge** toggle to start, pause, or resume.
- /colorcycle start and /colorcycle stop start and stop the challenge from the server console or as an operator.
- /colorcycle status shows the challenge status.

The challenge starts stopped. Settings and progress are saved separately for each world. On a dedicated server, only operators can change the challenge settings.

## Building

Use JDK 25. Run ./gradlew build here for 26.3, or in 26.4/ for 26.4. Run ./selftest.sh for unit tests.
