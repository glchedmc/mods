# Moving Safe Light

A moving circle of light wanders through the world; staying outside it draws hostile mobs toward you.

A Fabric gameplay challenge for Minecraft **26.3** and **26.4**, by GLCHD and Grok. Works in singleplayer and on a server that has this mod installed. Players connecting to a dedicated server should also install the mod to use its settings screen and HUD.

## How to play

A glowing safe circle wanders through the world. Stay inside its particle boundary to keep hostile mobs away. After a few seconds outside, nearby hostile mobs start hunting you, and arrows of particles point back toward the light. A tall beam marks the center. The light continues wandering ahead, so you must keep following it. Each player has their own safe light. If you travel very far away, such as through a teleport, the light relocates nearby. Temporary light blocks illuminate the center and are removed when the challenge stops.

## Controls

- /movinglight opens the dark settings screen, also available through Mod Hub, Mod Menu, or an unbound key in Options > Controls.
- Use the **Run challenge** toggle to start, pause, or resume.
- /movinglight start and /movinglight stop start and stop the challenge from the server console or as an operator.
- /movinglight status shows the challenge status.

The challenge starts stopped. Settings and progress are saved separately for each world. On a dedicated server, only operators can change the challenge settings.

## Building

Use JDK 25. Run ./gradlew build here for 26.3, or in 26.4/ for 26.4. Run ./selftest.sh for unit tests.
