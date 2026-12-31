# Walking Draws a Capture Area

Walking leaves a glowing trail; cross your own trail to close a loop and trap every hostile mob inside, but mobs that cross an open trail erase it.

A Fabric gameplay challenge for Minecraft **26.3** and **26.4**, by GLCHD and Grok. Works in singleplayer and on a server that has this mod installed. Players connecting to a dedicated server should also install the mod to use its settings screen and HUD.

## How to play

Walk normally to leave a glowing trail. Walk back across an earlier part of your trail to close a loop. Hostile mobs inside the loop are damaged and stunned, and successful captures heal you slightly and give experience. If a hostile mob crosses an open trail, it erases the trail and gains a short speed boost. Sneak to walk without adding to the trail. Larger loops can capture more mobs. Higher intensity makes trails fade sooner.

## Controls

- /capturetrail opens the dark settings screen, also available through Mod Hub, Mod Menu, or an unbound key in Options > Controls.
- Use the **Run challenge** toggle to start, pause, or resume.
- /capturetrail start and /capturetrail stop start and stop the challenge from the server console or as an operator.
- /capturetrail status shows the challenge status.

The challenge starts stopped. Settings and progress are saved separately for each world. On a dedicated server, only operators can change the challenge settings.

## Building

Use JDK 25. Run ./gradlew build here for 26.3, or in 26.4/ for 26.4. Run ./selftest.sh for unit tests.
