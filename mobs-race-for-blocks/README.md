# Mobs Race to Collect Blocks

Mobs and you race to collect glowing supply points; collect one to gain supplies and speed, or let a mob take it and become stronger.

A Fabric gameplay challenge for Minecraft **26.3** and **26.4**, by GLCHD and Grok. Works in singleplayer and on a server that has this mod installed. Players connecting to a dedicated server should also install the mod to use its settings screen and HUD.

## How to play

Glowing supply points appear on the ground near you, marked by a column of particles. Reach one before a hostile mob does to receive random supplies and a short speed boost. Nearby hostile mobs run toward supply points, and a mob that reaches one first becomes stronger, faster, and heals. Supply points disappear if nobody collects them in time. The HUD shows the distance to the nearest supply point.

## Controls

- /mobblockrace opens the dark settings screen, also available through Mod Hub, Mod Menu, or an unbound key in Options > Controls.
- Use the **Run challenge** toggle to start, pause, or resume.
- /mobblockrace start and /mobblockrace stop start and stop the challenge from the server console or as an operator.
- /mobblockrace status shows the challenge status.

The challenge starts stopped. Settings and progress are saved separately for each world. On a dedicated server, only operators can change the challenge settings.

## Building

Use JDK 25. Run ./gradlew build here for 26.3, or in 26.4/ for 26.4. Run ./selftest.sh for unit tests.
