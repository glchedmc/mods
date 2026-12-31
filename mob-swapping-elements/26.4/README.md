# Mobs Swap Places in Pairs

Paired hostile mobs periodically swap positions, making their approach unpredictable but visibly telegraphed.

A Fabric gameplay challenge for Minecraft **26.3** and **26.4**, by GLCHD and Grok. Works in singleplayer and on a server that has this mod installed. Players connecting to a dedicated server should also install the mod to use its settings screen and HUD.

## How to play

Nearby hostile mobs form pairs and periodically exchange positions. Before every swap, a colored line joins the pair and rings mark both locations. Watch the line and reposition before the mobs exchange places. Unsafe swaps are skipped, and bosses are excluded. Higher intensity makes pairs swap more often.

## Controls

- /pairswappingmobs opens the dark settings screen, also available through Mod Hub, Mod Menu, or an unbound key in Options > Controls.
- Use the **Run challenge** toggle to start, pause, or resume.
- /pairswappingmobs start and /pairswappingmobs stop start and stop the challenge from the server console or as an operator.
- /pairswappingmobs status shows the challenge status.

The challenge starts stopped. Settings and progress are saved separately for each world. On a dedicated server, only operators can change the challenge settings.

## Building

Use JDK 25. Run ./gradlew build here for 26.3, or in 26.4/ for 26.4. Run ./selftest.sh for unit tests.
