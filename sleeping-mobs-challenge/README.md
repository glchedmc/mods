# Sleeping Mobs Challenge

Most hostile mobs sleep until you come close or make noise, but sleeping groups wake together.

A Fabric gameplay challenge for Minecraft **26.3** and **26.4**, by GLCHD and Grok. Works in singleplayer and on a server that has this mod installed. Players connecting to a dedicated server should also install the mod to use its settings screen and HUD.

## How to play

Most hostile mobs fall asleep, shown by particles above their heads. Sneak past them quietly. Walking too close, breaking blocks, using or placing items, sprinting, jumping, and fighting can wake a mob, and the whole nearby group wakes together. Waking a group is a dangerous but useful moment: your first melee hit on a sleeping mob deals extra damage. Mobs go back to sleep after you move away and they calm down. Bosses and mobs that were already disabled are not affected.

## Controls

- /sleepingmobs opens the dark settings screen, also available through Mod Hub, Mod Menu, or an unbound key in Options > Controls.
- Use the **Run challenge** toggle to start, pause, or resume.
- /sleepingmobs start and /sleepingmobs stop start and stop the challenge from the server console or as an operator.
- /sleepingmobs status shows the challenge status.

The challenge starts stopped. Settings and progress are saved separately for each world. On a dedicated server, only operators can change the challenge settings.

## Building

Use JDK 25. Run ./gradlew build here for 26.3, or in 26.4/ for 26.4. Run ./selftest.sh for unit tests.
