# Bouncy Combat Combo

Hitting a mob bounces you upward and forward; stay airborne and hit another mob to keep a growing combo alive.

A Fabric gameplay challenge for Minecraft **26.3** and **26.4**, by GLCHD and Grok. Works in singleplayer and on a server that has this mod installed. Players connecting to a dedicated server should also install the mod to use its settings screen and HUD.

## How to play

Every hit on a hostile mob bounces you into the air. The bounce aims toward another visible hostile mob in front of you when possible. Hit another mob before landing to build a combo that adds bonus damage. A combo of five or more also gives brief resistance. Landing ends the combo. By default, combo bounces do not cause fall damage.

## Controls

- /bouncycombat opens the dark settings screen, also available through Mod Hub, Mod Menu, or an unbound key in Options > Controls.
- Use the **Run challenge** toggle to start, pause, or resume.
- /bouncycombat start and /bouncycombat stop start and stop the challenge from the server console or as an operator.
- /bouncycombat status shows the challenge status.

The challenge starts stopped. Settings and progress are saved separately for each world. On a dedicated server, only operators can change the challenge settings.

## Building

Use JDK 25. Run ./gradlew build here for 26.3, or in 26.4/ for 26.4. Run ./selftest.sh for unit tests.
