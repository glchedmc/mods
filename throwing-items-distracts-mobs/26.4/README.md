# Throwing Items Distracts Mobs

Hostile mobs investigate dropped items and fight over them; chosen items can be used as a temporary distraction.

A Fabric gameplay challenge for Minecraft **26.3** and **26.4**, by GLCHD and Grok. Works in singleplayer and on a server that has this mod installed. Players connecting to a dedicated server should also install the mod to use its settings screen and HUD.

## How to play

Press the drop key to throw bait. Nearby hostile mobs abandon you, walk to the item, and quarrel with each other when they arrive. Bait is never consumed, and picking it up ends the distraction. Attacking a distracted mob makes that mob turn against you. You can allow all thrown items, only food and valuables, or a custom list of items. After a distraction ends, those mobs cannot be distracted again for three seconds. Bosses ignore bait.

## Controls

- /mobdistractions opens the dark settings screen, also available through Mod Hub, Mod Menu, or an unbound key in Options > Controls.
- Use the **Run challenge** toggle to start, pause, or resume.
- /mobdistractions start and /mobdistractions stop start and stop the challenge from the server console or as an operator.
- /mobdistractions status shows the challenge status.

The challenge starts stopped. Settings and progress are saved separately for each world. On a dedicated server, only operators can change the challenge settings.

## Building

Use JDK 25. Run ./gradlew build here for 26.3, or in 26.4/ for 26.4. Run ./selftest.sh for unit tests.
