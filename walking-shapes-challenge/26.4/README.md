# Walking Shapes Challenge

Follow a changing movement pattern shown on screen, such as walking forward, circling, or jumping, to earn bonuses and avoid penalties.

A Fabric gameplay challenge for Minecraft **26.3** and **26.4**, by GLCHD and Grok. Works in singleplayer and on a server that has this mod installed. Players connecting to a dedicated server should also install the mod to use its settings screen and HUD.

## How to play

The HUD periodically asks you to perform a movement pattern: walk backward, sprint forward, jump, turn around, sneak, or strafe from side to side. Alternating sideways directions fills the strafing pattern fastest. Completing a pattern before time runs out heals you slightly, gives experience, and pushes nearby hostile mobs away. Missing a pattern hurts and slows you and may summon a hostile mob.

## Controls

- /walkingshapes opens the dark settings screen, also available through Mod Hub, Mod Menu, or an unbound key in Options > Controls.
- Use the **Run challenge** toggle to start, pause, or resume.
- /walkingshapes start and /walkingshapes stop start and stop the challenge from the server console or as an operator.
- /walkingshapes status shows the challenge status.

The challenge starts stopped. Settings and progress are saved separately for each world. On a dedicated server, only operators can change the challenge settings.

## Building

Use JDK 25. Run ./gradlew build here for 26.3, or in 26.4/ for 26.4. Run ./selftest.sh for unit tests.
