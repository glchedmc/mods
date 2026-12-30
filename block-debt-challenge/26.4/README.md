# Block Debt Challenge

Every broken block adds to a block debt that you must repay by placing blocks before the ground starts shaking.

A Fabric gameplay challenge for Minecraft **26.3** and **26.4**, by GLCHD and Grok. Works in singleplayer and on a server that has this mod installed. Players connecting to a dedicated server should also install the mod to use its settings screen and HUD.

## How to play

Every block you break adds to your personal block debt, and ores add double debt. Placing a block repays one point. Only successful placements count. When your debt reaches the limit, repeated ground shakes throw you and nearby hostile mobs into the air, slow you, and deal damage without destroying terrain. Place blocks until your debt falls below the limit. Debt is saved separately for each player and remains when you stop and resume the challenge; resetting clears it.

## Controls

- /blockdebt opens the dark settings screen, also available through Mod Hub, Mod Menu, or an unbound key in Options > Controls.
- Use the **Run challenge** toggle to start, pause, or resume.
- /blockdebt start and /blockdebt stop start and stop the challenge from the server console or as an operator.
- /blockdebt status shows the challenge status.

The challenge starts stopped. Settings and progress are saved separately for each world. On a dedicated server, only operators can change the challenge settings.

## Building

Use JDK 25. Run ./gradlew build here for 26.3, or in 26.4/ for 26.4. Run ./selftest.sh for unit tests.
