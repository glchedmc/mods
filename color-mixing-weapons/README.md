# Collected Colors Power Attacks

Breaking differently colored blocks collects color charges; combine colors, then release them to trigger a different attack.

A Fabric gameplay challenge for Minecraft **26.3** and **26.4**, by GLCHD and Grok. Works in singleplayer and on a server that has this mod installed. Players connecting to a dedicated server should also install the mod to use its settings screen and HUD.

## How to play

Breaking blocks collects red, green, or blue charges based on each block's color. Natural blocks show their charge as colored particles when broken. The charges mix together: red burns, green slows mobs and heals you, blue launches mobs, yellow burns and slows, purple blasts mobs away, cyan freezes mobs and heals you, and mixing all three does several things at once. Press sneak with at least two charges to release the attack. Collecting more than the maximum makes the colors overflow.

## Controls

- /collectedcolors opens the dark settings screen, also available through Mod Hub, Mod Menu, or an unbound key in Options > Controls.
- Use the **Run challenge** toggle to start, pause, or resume.
- /collectedcolors start and /collectedcolors stop start and stop the challenge from the server console or as an operator.
- /collectedcolors status shows the challenge status.

The challenge starts stopped. Settings and progress are saved separately for each world. On a dedicated server, only operators can change the challenge settings.

## Building

Use JDK 25. Run ./gradlew build here for 26.3, or in 26.4/ for 26.4. Run ./selftest.sh for unit tests.
