# Mobs Follow a Leader

Hostile mobs gather behind a marked leader and split its speed; defeat the leader to scatter the group before a new leader takes over.

A Fabric gameplay challenge for Minecraft **26.3** and **26.4**, by GLCHD and Grok. Works in singleplayer and on a server that has this mod installed. Players connecting to a dedicated server should also install the mod to use its settings screen and HUD.

## How to play

One nearby hostile mob becomes a marked leader, shown with a gold marker and the name Leader. Other hostile mobs gather behind it, and the more followers it has, the slower the leader moves. Defeat the leader to scatter and briefly stun the group; after a short pause, a new leader takes over. A leader that survives long enough also passes leadership to another mob.

## Controls

- /mobleaders opens the dark settings screen, also available through Mod Hub, Mod Menu, or an unbound key in Options > Controls.
- Use the **Run challenge** toggle to start, pause, or resume.
- /mobleaders start and /mobleaders stop start and stop the challenge from the server console or as an operator.
- /mobleaders status shows the challenge status.

The challenge starts stopped. Settings and progress are saved separately for each world. On a dedicated server, only operators can change the challenge settings.

## Building

Use JDK 25. Run ./gradlew build here for 26.3, or in 26.4/ for 26.4. Run ./selftest.sh for unit tests.
