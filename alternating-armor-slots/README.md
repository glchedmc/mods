# Alternating Armor Challenge

Armor slots take turns being active, and only the active pieces protect you; the cycle is shown on a countdown.

A Fabric gameplay challenge for Minecraft **26.3** and **26.4**, by GLCHD and Grok. Works in singleplayer and on a server that has this mod installed. Players connecting to a dedicated server should also install the mod to use its settings screen and HUD.

## How to play

Your helmet, chestplate, leggings, and boots take turns being active. Only active armor provides its normal armor and toughness; inactive pieces remain equipped and recover their protection when their turn returns. A countdown and particles show which piece is active. You can allow two active slots or retain some protection from inactive armor. The challenge removes only armor protection, not the items themselves.

## Controls

- /alternatingarmor opens the dark settings screen, also available through Mod Hub, Mod Menu, or an unbound key in Options > Controls.
- Use the **Run challenge** toggle to start, pause, or resume.
- /alternatingarmor start and /alternatingarmor stop start and stop the challenge from the server console or as an operator.
- /alternatingarmor status shows the challenge status.

The challenge starts stopped. Settings and progress are saved separately for each world. On a dedicated server, only operators can change the challenge settings.

## Building

Use JDK 25. Run ./gradlew build here for 26.3, or in 26.4/ for 26.4. Run ./selftest.sh for unit tests.
