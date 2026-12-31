# Standing Blocks Reflect Health

The temporary appearance of the ground around you changes with your health and grants different movement effects.

A Fabric gameplay challenge for Minecraft **26.3** and **26.4**, by GLCHD and Grok. Works in singleplayer and on a server that has this mod installed. Players connecting to a dedicated server should also install the mod to use its settings screen and HUD.

## How to play

The natural ground around you temporarily changes to reflect your health. When healthy, green moss makes you faster and helps you jump higher. When hurt, packed mud slightly slows you. At low health, dark ground slows you further and lowers your jumps. Dropping into critical health gives you a short escape burst, at most once every 30 seconds. The ground restores itself after you leave it or stop the challenge.

## Controls

- /healthground opens the dark settings screen, also available through Mod Hub, Mod Menu, or an unbound key in Options > Controls.
- Use the **Run challenge** toggle to start, pause, or resume.
- /healthground start and /healthground stop start and stop the challenge from the server console or as an operator.
- /healthground status shows the challenge status.

The challenge starts stopped. Settings and progress are saved separately for each world. On a dedicated server, only operators can change the challenge settings.

## Building

Use JDK 25. Run ./gradlew build here for 26.3, or in 26.4/ for 26.4. Run ./selftest.sh for unit tests.
