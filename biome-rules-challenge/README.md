# Biome Rules Challenge

Every kind of biome enforces its own survival rule, from freezing when standing still in snow to extra hunger in deserts.

A Fabric gameplay challenge for Minecraft **26.3** and **26.4**, by GLCHD and Grok. Works in singleplayer and on a server that has this mod installed. Players connecting to a dedicated server should also install the mod to use its settings screen and HUD.

## How to play

Each type of biome has a different rule, displayed on your HUD. Forests can entangle you, deserts drain hunger, snow freezes you if you stand still, mountains slow your mining below Y=80, oceans and rivers increase hunger while you are on land, and swamps and jungles slow sprinting. The Nether and the End have their own rules. Most biomes also offer an advantage. You get a short adaptation period when entering a new biome type.

## Controls

- /biomerules opens the dark settings screen, also available through Mod Hub, Mod Menu, or an unbound key in Options > Controls.
- Use the **Run challenge** toggle to start, pause, or resume.
- /biomerules start and /biomerules stop start and stop the challenge from the server console or as an operator.
- /biomerules status shows the challenge status.

The challenge starts stopped. Settings and progress are saved separately for each world. On a dedicated server, only operators can change the challenge settings.

## Building

Use JDK 25. Run ./gradlew build here for 26.3, or in 26.4/ for 26.4. Run ./selftest.sh for unit tests.
