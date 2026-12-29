# Ground Color Protection

Stand on different colored blocks to gain resistance to a matching group of mobs; the protective color changes as you mine.

A Fabric gameplay challenge for Minecraft **26.3** and **26.4**, by GLCHD and Grok. Works in singleplayer and on a server that has this mod installed. Players connecting to a dedicated server should also install the mod to use its settings screen and HUD.

## How to play

The HUD shows a protective color and the group of mobs it protects against. Stand on a block of that color to take much less damage from that group; standing on other colors leaves you slightly more vulnerable. Every set number of mined blocks changes the required color, so look at the next color and carry a few useful building blocks. The colored particles under you match the color you need. The default cycle uses six common ground colors; the optional cycle adds dark colors.

## Controls

- /groundprotection opens the dark settings screen, also available through Mod Hub, Mod Menu, or an unbound key in Options > Controls.
- Use the **Run challenge** toggle to start, pause, or resume.
- /groundprotection start and /groundprotection stop start and stop the challenge from the server console or as an operator.
- /groundprotection status shows the challenge status.

The challenge starts stopped. Settings and progress are saved separately for each world. On a dedicated server, only operators can change the challenge settings.

## Building

Use JDK 25. Run ./gradlew build here for 26.3, or in 26.4/ for 26.4. Run ./selftest.sh for unit tests.
