# Food Changes Your Size

Foods change your body size and movement: meat makes you giant, fruit makes you tiny, and eating the same food twice causes a backlash.

A Fabric gameplay challenge for Minecraft **26.3** and **26.4**, by GLCHD and Grok. Works in singleplayer and on a server that has this mod installed. Players connecting to a dedicated server should also install the mod to use its settings screen and HUD.

## How to play

Every food you eat changes your size for a limited time:
- Meat and fish make you a giant with stronger attacks but slower movement.
- Fruit and other small sweet foods make you tiny, faster, and weaker.
- Bread, potatoes, and stews make you slightly larger and give you resistance.
- Other foods make you a little smaller and let you jump higher.

Eating the same food twice in a row cancels the effect and causes a backlash. Sizes return to normal when the effect ends or the challenge stops.

## Controls

- /foodsize opens the dark settings screen, also available through Mod Hub, Mod Menu, or an unbound key in Options > Controls.
- Use the **Run challenge** toggle to start, pause, or resume.
- /foodsize start and /foodsize stop start and stop the challenge from the server console or as an operator.
- /foodsize status shows the challenge status.

The challenge starts stopped. Settings and progress are saved separately for each world. On a dedicated server, only operators can change the challenge settings.

## Building

Use JDK 25. Run ./gradlew build here for 26.3, or in 26.4/ for 26.4. Run ./selftest.sh for unit tests.
