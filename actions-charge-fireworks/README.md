# Alternating Actions Charge Fireworks

Alternate between mining, building, jumping, and fighting to charge a firework; releasing a full charge launches a burst, while hoarding it makes the firework blow back on you.

A Fabric gameplay challenge for Minecraft **26.3** and **26.4**, by GLCHD and Grok. Works in singleplayer and on a server that has this mod installed. Players connecting to a dedicated server should also install the mod to use its settings screen and HUD.

## How to play

Alternate between mining, placing blocks, jumping, and hitting hostile mobs. Each action that differs from your previous action charges a firework. When the firework is fully charged, press sneak to launch it in the direction you are looking. The firework damages and launches nearby hostile mobs without breaking blocks. If you do not release it in time, it backfires on you.

## Controls

- /actionfireworks opens the dark settings screen, also available through Mod Hub, Mod Menu, or an unbound key in Options > Controls.
- Use the **Run challenge** toggle to start, pause, or resume.
- /actionfireworks start and /actionfireworks stop start and stop the challenge from the server console or as an operator.
- /actionfireworks status shows the challenge status.

The challenge starts stopped. Settings and progress are saved separately for each world. On a dedicated server, only operators can change the challenge settings.

## Building

Use JDK 25. Run ./gradlew build here for 26.3, or in 26.4/ for 26.4. Run ./selftest.sh for unit tests.
