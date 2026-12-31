# Eating Food Creates Weather Clouds

Each kind of food creates a small weather cloud where you eat it: fish bring icy clouds, fruit brings healing rain, and meat brings lightning.

A Fabric gameplay challenge for Minecraft **26.3** and **26.4**, by GLCHD and Grok. Works in singleplayer and on a server that has this mod installed. Players connecting to a dedicated server should also install the mod to use its settings screen and HUD.

## How to play

Finishing a food creates a small weather cloud above where you ate it. Fish creates an icy cloud that slows hostile mobs inside it. Fruit and vegetables create healing rain that slowly heals you while you stand under it. Meat creates a storm cloud that strikes nearby hostile mobs with lightning. Other foods create a misty cloud that gives you regeneration while you stand in it. Clouds fade after their lifetime ends.

## Controls

- /foodweather opens the dark settings screen, also available through Mod Hub, Mod Menu, or an unbound key in Options > Controls.
- Use the **Run challenge** toggle to start, pause, or resume.
- /foodweather start and /foodweather stop start and stop the challenge from the server console or as an operator.
- /foodweather status shows the challenge status.

The challenge starts stopped. Settings and progress are saved separately for each world. On a dedicated server, only operators can change the challenge settings.

## Building

Use JDK 25. Run ./gradlew build here for 26.3, or in 26.4/ for 26.4. Run ./selftest.sh for unit tests.
