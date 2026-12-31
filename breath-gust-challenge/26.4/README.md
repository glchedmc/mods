# Breath Gust Challenge

Your breath builds while you stand still; press sneak to blow a gust that pushes hostile mobs away, but sneaking for too long leaves you out of breath.

A Fabric gameplay challenge for Minecraft **26.3** and **26.4**, by GLCHD and Grok. Works in singleplayer and on a server that has this mod installed. Players connecting to a dedicated server should also install the mod to use its settings screen and HUD.

## How to play

Stand still to build up breath, shown on the HUD and as a ring of particles around your feet. Hold sneak to take a deep breath, then release sneak to blow a gust in the direction you face. The gust pushes hostile mobs in front of you away and can damage them; a fuller breath makes a stronger, longer gust. Holding sneak longer than the sneak limit leaves you out of breath, empties your breath, and briefly weakens you. Moving drains stored breath slowly.

## Controls

- /breathgust opens the dark settings screen, also available through Mod Hub, Mod Menu, or an unbound key in Options > Controls.
- Use the **Run challenge** toggle to start, pause, or resume.
- /breathgust start and /breathgust stop start and stop the challenge from the server console or as an operator.
- /breathgust status shows the challenge status.

The challenge starts stopped. Settings and progress are saved separately for each world. On a dedicated server, only operators can change the challenge settings.

## Building

Use JDK 25. Run ./gradlew build here for 26.3, or in 26.4/ for 26.4. Run ./selftest.sh for unit tests.
