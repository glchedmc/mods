# Stored Damage Shockwave

Part of the damage you take is stored as a charge. Jump to release it as a shockwave before it overloads and hurts you.

A Fabric gameplay challenge for Minecraft **26.3** and **26.4**, by GLCHD and Grok. Works in singleplayer and on a server that has this mod installed. Players connecting to a dedicated server should also install the mod to use its settings screen and HUD.

## How to play

Part of every hit you take is stored as a visible charge. Jump to release the charge as a shockwave that damages and knocks back nearby hostile mobs. If the charge reaches its maximum or you wait too long, it overloads: the shockwave still fires, but you also take half of the stored charge as damage.

## Controls

- /damageshockwave opens the dark settings screen, also available through Mod Hub, Mod Menu, or an unbound key in Options > Controls.
- Use the **Run challenge** toggle to start, pause, or resume.
- /damageshockwave start and /damageshockwave stop start and stop the challenge from the server console or as an operator.
- /damageshockwave status shows the challenge status.

The challenge starts stopped. Settings and progress are saved separately for each world. On a dedicated server, only operators can change the challenge settings.

## Building

Use JDK 25. Run ./gradlew build here for 26.3, or in 26.4/ for 26.4. Run ./selftest.sh for unit tests.
