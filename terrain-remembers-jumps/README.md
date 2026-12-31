# Terrain Remembers Jumps

Jumping leaves a temporary bounce spot that launches the next creature stepping on it.

A Fabric gameplay challenge for Minecraft **26.3** and **26.4**, by GLCHD and Grok. Works in singleplayer and on a server that has this mod installed. Players connecting to a dedicated server should also install the mod to use its settings screen and HUD.

## How to play

Every jump and landing can leave a temporary glowing bounce spot where you took off or landed. The first creature to step on an active spot is launched into the air, and the spot disappears. Use spots to disrupt charging mobs or to launch yourself upward. You are safe from your own takeoff spot for one second. Sneak to avoid creating or triggering spots. Landing slowly after a bounce protects you from fall damage briefly.

## Controls

- /jumptraces opens the dark settings screen, also available through Mod Hub, Mod Menu, or an unbound key in Options > Controls.
- Use the **Run challenge** toggle to start, pause, or resume.
- /jumptraces start and /jumptraces stop start and stop the challenge from the server console or as an operator.
- /jumptraces status shows the challenge status.

The challenge starts stopped. Settings and progress are saved separately for each world. On a dedicated server, only operators can change the challenge settings.

## Building

Use JDK 25. Run ./gradlew build here for 26.3, or in 26.4/ for 26.4. Run ./selftest.sh for unit tests.
