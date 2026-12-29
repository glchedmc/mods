# Returning Chunk Challenge

Every few minutes you must return to a marked area or face increasing penalties; the safe area moves as you progress.

A Fabric gameplay challenge for Minecraft **26.3** and **26.4**, by GLCHD and Grok. Works in singleplayer and on a server that has this mod installed. Players connecting to a dedicated server should also install the mod to use its settings screen and HUD.

## How to play

The chunk where you start becomes your marked return area. Every time you leave it, a countdown begins. Return before time runs out to reset the timer. If you are late, penalties get worse: slowness and hunger, then weakness, attracting hostile mobs, mining fatigue, and finally damage. Defeating enough hostile mobs or mining enough blocks moves the return area to your current chunk, as soon as you are safely on the ground. Entering another dimension marks a new area there. Colored borders and guide particles show you where to go.

## Controls

- /returningchunks opens the dark settings screen, also available through Mod Hub, Mod Menu, or an unbound key in Options > Controls.
- Use the **Run challenge** toggle to start, pause, or resume.
- /returningchunks start and /returningchunks stop start and stop the challenge from the server console or as an operator.
- /returningchunks status shows the challenge status.

The challenge starts stopped. Settings and progress are saved separately for each world. On a dedicated server, only operators can change the challenge settings.

## Building

Use JDK 25. Run ./gradlew build here for 26.3, or in 26.4/ for 26.4. Run ./selftest.sh for unit tests.
