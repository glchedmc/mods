# Ring Race Survival

Fly or run through a chain of floating rings before each one expires; completed chains reward you, and missed rings make nearby hostile mobs faster.

A Fabric gameplay challenge for Minecraft **26.3** and **26.4**, by GLCHD and Grok. Works in singleplayer and on a server that has this mod installed. Players connecting to a dedicated server should also install the mod to use its settings screen and HUD.

## How to play

A ring of particles appears near you. Run, jump, or fly through it before its timer runs out, and the next ring appears a short distance away in a new direction. Passing through every ring of a chain heals you and gives experience. If a ring expires, the chain resets and nearby hostile mobs become faster for a few seconds. The HUD shows your progress, the time left, and the distance to the ring.

## Controls

- /ringrace opens the dark settings screen, also available through Mod Hub, Mod Menu, or an unbound key in Options > Controls.
- Use the **Run challenge** toggle to start, pause, or resume.
- /ringrace start and /ringrace stop start and stop the challenge from the server console or as an operator.
- /ringrace status shows the challenge status.

The challenge starts stopped. Settings and progress are saved separately for each world. On a dedicated server, only operators can change the challenge settings.

## Building

Use JDK 25. Run ./gradlew build here for 26.3, or in 26.4/ for 26.4. Run ./selftest.sh for unit tests.
