# Mobs Copy Your Actions

Nearby hostile mobs copy your jumping, sprinting, eating, and mining, gaining matching strengths. Sneaking keeps them from copying you.

A Fabric gameplay challenge for Minecraft **26.3** and **26.4**, by GLCHD and Grok. Works in singleplayer and on a server that has this mod installed. Players connecting to a dedicated server should also install the mod to use its settings screen and HUD.

## How to play

Hostile mobs within range copy your actions. Jumping makes them jump, sprinting gives them speed, eating heals them, and breaking blocks gives them strength. Sneak to act without being copied. Each copying effect can be enabled or disabled separately.

## Controls

- /copyingmobs opens the dark settings screen, also available through Mod Hub, Mod Menu, or an unbound key in Options > Controls.
- Use the **Run challenge** toggle to start, pause, or resume.
- /copyingmobs start and /copyingmobs stop start and stop the challenge from the server console or as an operator.
- /copyingmobs status shows the challenge status.

The challenge starts stopped. Settings and progress are saved separately for each world. On a dedicated server, only operators can change the challenge settings.

## Building

Use JDK 25. Run ./gradlew build here for 26.3, or in 26.4/ for 26.4. Run ./selftest.sh for unit tests.
