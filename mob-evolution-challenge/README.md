# Mobs Evolve After Kills

Each mob species evolves after you defeat enough of that species, gaining a visible new ability.

A Fabric gameplay challenge for Minecraft **26.3** and **26.4**, by GLCHD and Grok. Works in singleplayer and on a server that has this mod installed. Players connecting to a dedicated server should also install the mod to use its settings screen and HUD.

## How to play

Every hostile species evolves after you defeat enough of its members. Stage 1 mobs grow slightly, move faster, and leap toward you. Stage 2 adds armor and a knockback shockwave at close range. Stage 3 adds fire resistance and a line of fire that ignites players within seven blocks. All loaded members of that species near an active player gain the evolution. Evolution progress is shared across the world and saved; stopping the challenge pauses it and removes the bonuses, while resetting the challenge clears progress. Bosses do not evolve.

## Controls

- /mobevolution opens the dark settings screen, also available through Mod Hub, Mod Menu, or an unbound key in Options > Controls.
- Use the **Run challenge** toggle to start, pause, or resume.
- /mobevolution start and /mobevolution stop start and stop the challenge from the server console or as an operator.
- /mobevolution status shows the challenge status.

The challenge starts stopped. Settings and progress are saved separately for each world. On a dedicated server, only operators can change the challenge settings.

## Building

Use JDK 25. Run ./gradlew build here for 26.3, or in 26.4/ for 26.4. Run ./selftest.sh for unit tests.
