# Pressure Changes With Depth

Going deeper builds pressure that slows you down; returning upward or defeating mobs releases the pressure.

A Fabric gameplay challenge for Minecraft **26.3** and **26.4**, by GLCHD and Grok. Works in singleplayer and on a server that has this mod installed. Players connecting to a dedicated server should also install the mod to use its settings screen and HUD.

## How to play

Below Y=60 in the Overworld, pressure steadily builds, faster the deeper you go. Pressure slows your movement and lowers your jumps; at 100% it periodically crushes you. Climb back above the safe height to release pressure quickly, or defeat hostile mobs to release part of it. Sneaking halves the buildup. The safe height is 20 blocks higher in the Nether and 10 blocks lower in the End.

## Controls

- /depthpressure opens the dark settings screen, also available through Mod Hub, Mod Menu, or an unbound key in Options > Controls.
- Use the **Run challenge** toggle to start, pause, or resume.
- /depthpressure start and /depthpressure stop start and stop the challenge from the server console or as an operator.
- /depthpressure status shows the challenge status.

The challenge starts stopped. Settings and progress are saved separately for each world. On a dedicated server, only operators can change the challenge settings.

## Building

Use JDK 25. Run ./gradlew build here for 26.3, or in 26.4/ for 26.4. Run ./selftest.sh for unit tests.
