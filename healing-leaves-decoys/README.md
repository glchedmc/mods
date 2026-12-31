# Healing Leaves Decoys

Healing creates a decoy where you stand that draws hostile mobs toward it, but overhealing turns the decoy into a monster.

A Fabric gameplay challenge for Minecraft **26.3** and **26.4**, by GLCHD and Grok. Works in singleplayer and on a server that has this mod installed. Players connecting to a dedicated server should also install the mod to use its settings screen and HUD.

## How to play

As you regain health, you leave a decoy at your current position for every 4 health restored. Decoys attract nearby hostile mobs for a short time. If you create another decoy while the maximum number is already active, the oldest decoy becomes a monster. Spread out your healing and use decoys to slip away from fights. Decoys disappear when the challenge stops.

## Controls

- /healingdecoys opens the dark settings screen, also available through Mod Hub, Mod Menu, or an unbound key in Options > Controls.
- Use the **Run challenge** toggle to start, pause, or resume.
- /healingdecoys start and /healingdecoys stop start and stop the challenge from the server console or as an operator.
- /healingdecoys status shows the challenge status.

The challenge starts stopped. Settings and progress are saved separately for each world. On a dedicated server, only operators can change the challenge settings.

## Building

Use JDK 25. Run ./gradlew build here for 26.3, or in 26.4/ for 26.4. Run ./selftest.sh for unit tests.
