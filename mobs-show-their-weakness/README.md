# Mobs Show Their Weakness

Each hostile mob displays a required counter move, such as attacking from behind or jumping nearby; perform it to stagger the mob.

A Fabric gameplay challenge for Minecraft **26.3** and **26.4**, by GLCHD and Grok. Works in singleplayer and on a server that has this mod installed. Players connecting to a dedicated server should also install the mod to use its settings screen and HUD.

## How to play

Every hostile mob shows its weakness above its head: hit it from behind, jump nearby, hit it while sneaking, or hit it while sprinting. Performing the right counter move staggers the mob, slowing and weakening it for a few seconds; staggered mobs take normal hits. A wrong hit is blocked by default and can hurt you a little. The HUD shows the weakness of the nearest hostile mob.

## Controls

- /mobweakness opens the dark settings screen, also available through Mod Hub, Mod Menu, or an unbound key in Options > Controls.
- Use the **Run challenge** toggle to start, pause, or resume.
- /mobweakness start and /mobweakness stop start and stop the challenge from the server console or as an operator.
- /mobweakness status shows the challenge status.

The challenge starts stopped. Settings and progress are saved separately for each world. On a dedicated server, only operators can change the challenge settings.

## Building

Use JDK 25. Run ./gradlew build here for 26.3, or in 26.4/ for 26.4. Run ./selftest.sh for unit tests.
