# Hot Potato Spark Challenge

A lit spark sticks to you; hit a mob to pass it on before its fuse runs out, or take the blast yourself.

A Fabric gameplay challenge for Minecraft **26.3** and **26.4**, by GLCHD and Grok. Works in singleplayer and on a server that has this mod installed. Players connecting to a dedicated server should also install the mod to use its settings screen and HUD.

## How to play

When hostile mobs are nearby, a burning spark periodically attaches to you. Attack a hostile mob to pass the spark to it. You can pass it to another mob by attacking that mob; the first two passes each add one second. If the fuse ends while a mob carries the spark, it damages nearby hostile mobs. If it ends while you carry it, you take damage. Blasts never break blocks. Defeating the carrier puts out the spark unless the return setting is enabled.

## Controls

- /hotspark opens the dark settings screen, also available through Mod Hub, Mod Menu, or an unbound key in Options > Controls.
- Use the **Run challenge** toggle to start, pause, or resume.
- /hotspark start and /hotspark stop start and stop the challenge from the server console or as an operator.
- /hotspark status shows the challenge status.

The challenge starts stopped. Settings and progress are saved separately for each world. On a dedicated server, only operators can change the challenge settings.

## Building

Use JDK 25. Run ./gradlew build here for 26.3, or in 26.4/ for 26.4. Run ./selftest.sh for unit tests.
