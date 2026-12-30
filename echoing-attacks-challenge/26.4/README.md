# Echoing Attacks Challenge

Your attacks repeat a few seconds later in the same place, striking anything that is still there.

A Fabric gameplay challenge for Minecraft **26.3** and **26.4**, by GLCHD and Grok. Works in singleplayer and on a server that has this mod installed. Players connecting to a dedicated server should also install the mod to use its settings screen and HUD.

## How to play

Every successful melee or projectile attack against a mob leaves a marked location. After a short delay, the attack repeats at that exact spot and strikes hostile mobs still inside it. The echo also hurts you for half damage if you are standing there, so attack and move away, or lure enemies back into the marked area. Echoes never hurt passive animals or other players, and they do not create more echoes. Higher intensity makes the echo happen sooner.

## Controls

- /echoingattacks opens the dark settings screen, also available through Mod Hub, Mod Menu, or an unbound key in Options > Controls.
- Use the **Run challenge** toggle to start, pause, or resume.
- /echoingattacks start and /echoingattacks stop start and stop the challenge from the server console or as an operator.
- /echoingattacks status shows the challenge status.

The challenge starts stopped. Settings and progress are saved separately for each world. On a dedicated server, only operators can change the challenge settings.

## Building

Use JDK 25. Run ./gradlew build here for 26.3, or in 26.4/ for 26.4. Run ./selftest.sh for unit tests.
