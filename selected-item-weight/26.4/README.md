# Selected Item Controls Weight

The item in your hand changes your body weight: heavy items slow you but make landing shockwaves, while light items make you faster and let you jump higher.

A Fabric gameplay challenge for Minecraft **26.3** and **26.4**, by GLCHD and Grok. Works in singleplayer and on a server that has this mod installed. Players connecting to a dedicated server should also install the mod to use its settings screen and HUD.

## How to play

The item in your main hand changes your body weight. Heavy metals, stone, buckets, and dense weapons make you slower and lower your jumps, but resist knockback and turn every jump landing into a shockwave that hits hostile mobs. Light items and an empty hand make you faster, jump higher, and take less fall damage. Wearing a full set of heavy armor adds weight. Switch hotbar slots during a fight or while exploring to use the right weight for the moment.

## Controls

- /itemweight opens the dark settings screen, also available through Mod Hub, Mod Menu, or an unbound key in Options > Controls.
- Use the **Run challenge** toggle to start, pause, or resume.
- /itemweight start and /itemweight stop start and stop the challenge from the server console or as an operator.
- /itemweight status shows the challenge status.

The challenge starts stopped. Settings and progress are saved separately for each world. On a dedicated server, only operators can change the challenge settings.

## Building

Use JDK 25. Run ./gradlew build here for 26.3, or in 26.4/ for 26.4. Run ./selftest.sh for unit tests.
