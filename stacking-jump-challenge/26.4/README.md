# Jumping Leaves Platforms

Jumping creates a temporary platform beneath you, but each platform consumes a building block or some hunger.

A Fabric gameplay challenge for Minecraft **26.3** and **26.4**, by GLCHD and Grok. Works in singleplayer and on a server that has this mod installed. Players connecting to a dedicated server should also install the mod to use its settings screen and HUD.

## How to play

Every jump creates a temporary glass platform. Jump forward to bridge a gap or raise a step; jump straight up to stack a platform beneath you. Each platform costs one common building block, or hunger if you have no building blocks. The cost type, platform size, and lifetime are configurable. Higher intensity makes platforms disappear sooner and increases hunger costs. Sneak-jump to avoid creating a platform, or press sneak while falling to make one rescue platform before you land. Platforms cannot be mined into free blocks, and their original empty space is restored when they expire or the challenge stops.

## Controls

- /jumpplatforms opens the dark settings screen, also available through Mod Hub, Mod Menu, or an unbound key in Options > Controls.
- Use the **Run challenge** toggle to start, pause, or resume.
- /jumpplatforms start and /jumpplatforms stop start and stop the challenge from the server console or as an operator.
- /jumpplatforms status shows the challenge status.

The challenge starts stopped. Settings and progress are saved separately for each world. On a dedicated server, only operators can change the challenge settings.

## Building

Use JDK 25. Run ./gradlew build here for 26.3, or in 26.4/ for 26.4. Run ./selftest.sh for unit tests.
