# Damage Transfer Challenge

Taking damage marks nearby mobs; attacking before the mark expires transfers stored damage, while waiting makes you absorb it.

A Fabric gameplay challenge for Minecraft **26.3** and **26.4**, by GLCHD and Grok. Works in singleplayer and on a server that has this mod installed. Players connecting to a dedicated server should also install the mod to use its settings screen and HUD.

## How to play

When you take damage near hostile mobs, part of that damage is stored and up to eight nearby hostile mobs are marked. Attack a marked mob before the timer runs out to transfer the stored damage to it with a bonus. If the timer expires, you absorb the stored damage yourself. If no hostile mobs are nearby, damage applies normally. Stopping the challenge clears any stored damage.

## Controls

- /damagetransfer opens the dark settings screen, also available through Mod Hub, Mod Menu, or an unbound key in Options > Controls.
- Use the **Run challenge** toggle to start, pause, or resume.
- /damagetransfer start and /damagetransfer stop start and stop the challenge from the server console or as an operator.
- /damagetransfer status shows the challenge status.

The challenge starts stopped. Settings and progress are saved separately for each world. On a dedicated server, only operators can change the challenge settings.

## Building

Use JDK 25. Run ./gradlew build here for 26.3, or in 26.4/ for 26.4. Run ./selftest.sh for unit tests.
