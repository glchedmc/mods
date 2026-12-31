# Blocks Store Light

Breaking blocks in bright light stores energy that can power a burst of speed; breaking blocks in darkness releases hostile energy.

A Fabric gameplay challenge for Minecraft **26.3** and **26.4**, by GLCHD and Grok. Works in singleplayer and on a server that has this mod installed. Players connecting to a dedicated server should also install the mod to use its settings screen and HUD.

## How to play

Break blocks in bright light to store light energy. By default, sneak and jump to spend that energy on a burst of speed and haste; you can instead release it automatically when full. Breaking blocks in darkness builds hostile energy. When the darkness meter fills, it hurts you and empowers nearby hostile mobs. Standing in bright light slowly drains darkness, and defeating hostile mobs drains more. Stored energy is saved with your world.

## Controls

- /lightstorage opens the dark settings screen, also available through Mod Hub, Mod Menu, or an unbound key in Options > Controls.
- Use the **Run challenge** toggle to start, pause, or resume.
- /lightstorage start and /lightstorage stop start and stop the challenge from the server console or as an operator.
- /lightstorage status shows the challenge status.

The challenge starts stopped. Settings and progress are saved separately for each world. On a dedicated server, only operators can change the challenge settings.

## Building

Use JDK 25. Run ./gradlew build here for 26.3, or in 26.4/ for 26.4. Run ./selftest.sh for unit tests.
