# Broken Blocks Become Bubbles

Breaking some blocks releases rising bubbles; touch a bubble to float upward, but hostile mobs can ride bubbles too.

A Fabric gameplay challenge for Minecraft **26.3** and **26.4**, by GLCHD and Grok. Works in singleplayer and on a server that has this mod installed. Players connecting to a dedicated server should also install the mod to use its settings screen and HUD.

## How to play

Breaking blocks releases bubbles that slowly rise into the air. Touch a bubble to float upward; when it pops, you receive a short slow-falling effect. Hostile mobs can also touch bubbles and float, which lets them reach higher places but damages them slightly when the bubble pops. Use bubbles to climb or escape.

## Controls

- /blockbubbles opens the dark settings screen, also available through Mod Hub, Mod Menu, or an unbound key in Options > Controls.
- Use the **Run challenge** toggle to start, pause, or resume.
- /blockbubbles start and /blockbubbles stop start and stop the challenge from the server console or as an operator.
- /blockbubbles status shows the challenge status.

The challenge starts stopped. Settings and progress are saved separately for each world. On a dedicated server, only operators can change the challenge settings.

## Building

Use JDK 25. Run ./gradlew build here for 26.3, or in 26.4/ for 26.4. Run ./selftest.sh for unit tests.
