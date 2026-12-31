# Footprint Echo Challenge

Your footsteps leave glowing footprints that lead hostile mobs along your trail until the footprints fade.

A Fabric gameplay challenge for Minecraft **26.3** and **26.4**, by GLCHD and Grok. Works in singleplayer and on a server that has this mod installed. Players connecting to a dedicated server should also install the mod to use its settings screen and HUD.

## How to play

Walking leaves a trail of glowing footprints. Hostile mobs pick up your trail and follow it footprint by footprint until you get close enough for them to attack. Footprints fade after a few seconds. Sneak to avoid leaving new footprints, or step into water to wash away your current trail. Bosses are excluded. Double back, sneak, or cross water to lose pursuers on your way through the world.

## Controls

- /footprintecho opens the dark settings screen, also available through Mod Hub, Mod Menu, or an unbound key in Options > Controls.
- Use the **Run challenge** toggle to start, pause, or resume.
- /footprintecho start and /footprintecho stop start and stop the challenge from the server console or as an operator.
- /footprintecho status shows the challenge status.

The challenge starts stopped. Settings and progress are saved separately for each world. On a dedicated server, only operators can change the challenge settings.

## Building

Use JDK 25. Run ./gradlew build here for 26.3, or in 26.4/ for 26.4. Run ./selftest.sh for unit tests.
