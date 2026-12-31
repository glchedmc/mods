# Ground Painting Battle

Walking paints natural ground in your color while hostile mobs paint it in theirs; your paint speeds you up, and mob paint empowers nearby mobs.

A Fabric gameplay challenge for Minecraft **26.3** and **26.4**, by GLCHD and Grok. Works in singleplayer and on a server that has this mod installed. Players connecting to a dedicated server should also install the mod to use its settings screen and HUD.

## How to play

Walking paints natural ground blocks under you with green wool for a short time. Standing on your own paint gives you speed. Nearby hostile mobs paint the ground under them red, and standing on mob paint makes those mobs stronger and faster. Walking over the other side's paint repaints it in your color. Painted blocks return to normal when their lifetime ends or the challenge stops.

## Controls

- /groundpainting opens the dark settings screen, also available through Mod Hub, Mod Menu, or an unbound key in Options > Controls.
- Use the **Run challenge** toggle to start, pause, or resume.
- /groundpainting start and /groundpainting stop start and stop the challenge from the server console or as an operator.
- /groundpainting status shows the challenge status.

The challenge starts stopped. Settings and progress are saved separately for each world. On a dedicated server, only operators can change the challenge settings.

## Building

Use JDK 25. Run ./gradlew build here for 26.3, or in 26.4/ for 26.4. Run ./selftest.sh for unit tests.
