# Every Third Action Changes

Every third action of the same kind triggers a special effect: the third mined block breaks nearby blocks, the third hit launches a wave, and repeated jumps launch you higher.

A Fabric gameplay challenge for Minecraft **26.3** and **26.4**, by GLCHD and Grok. Works in singleplayer and on a server that has this mod installed. Players connecting to a dedicated server should also install the mod to use its settings screen and HUD.

## How to play

Each kind of action has its own counter. Every third natural block you mine breaks nearby natural blocks around it and drops their items. Every third hit on a hostile mob releases a shockwave that damages and pushes nearby hostile mobs. Every third jump launches you much higher and gives you slow falling. The HUD shows how many actions remain before each third action. Only natural blocks such as stone, dirt, and sand are broken by the mining effect.

## Controls

- /thirdaction opens the dark settings screen, also available through Mod Hub, Mod Menu, or an unbound key in Options > Controls.
- Use the **Run challenge** toggle to start, pause, or resume.
- /thirdaction start and /thirdaction stop start and stop the challenge from the server console or as an operator.
- /thirdaction status shows the challenge status.

The challenge starts stopped. Settings and progress are saved separately for each world. On a dedicated server, only operators can change the challenge settings.

## Building

Use JDK 25. Run ./gradlew build here for 26.3, or in 26.4/ for 26.4. Run ./selftest.sh for unit tests.
