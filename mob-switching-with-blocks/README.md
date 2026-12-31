# Hitting Mobs Switches Your Position

Hitting a mob charges a switch that exchanges your position with that mob after a visible countdown.

A Fabric gameplay challenge for Minecraft **26.3** and **26.4**, by GLCHD and Grok. Works in singleplayer and on a server that has this mod installed. Players connecting to a dedicated server should also install the mod to use its settings screen and HUD.

## How to play

Repeatedly hit the same hostile mob to charge a position switch. A colored line then connects you to that mob, and after a countdown you exchange positions. Kill the marked mob before the countdown ends to cancel the switch. Unsafe locations cancel the switch, and bosses never switch. Enable the optional block setting to gain some charge by mining. Use switches to escape crowds or reach an enemy on higher ground.

## Controls

- /mobblockswitch opens the dark settings screen, also available through Mod Hub, Mod Menu, or an unbound key in Options > Controls.
- Use the **Run challenge** toggle to start, pause, or resume.
- /mobblockswitch start and /mobblockswitch stop start and stop the challenge from the server console or as an operator.
- /mobblockswitch status shows the challenge status.

The challenge starts stopped. Settings and progress are saved separately for each world. On a dedicated server, only operators can change the challenge settings.

## Building

Use JDK 25. Run ./gradlew build here for 26.3, or in 26.4/ for 26.4. Run ./selftest.sh for unit tests.
