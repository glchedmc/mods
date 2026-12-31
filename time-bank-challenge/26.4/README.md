# Time Bank Challenge

Actions spend from a visible time bank; defeating mobs and discovering new places refill it, while emptying it slows you down.

A Fabric gameplay challenge for Minecraft **26.3** and **26.4**, by GLCHD and Grok. Works in singleplayer and on a server that has this mod installed. Players connecting to a dedicated server should also install the mod to use its settings screen and HUD.

## How to play

You carry a personal bank of time. Time drains continuously, and mining, placing blocks, jumping, and landing attacks spend additional time. Defeating hostile mobs and visiting new areas refill the bank. If it empties, you move much more slowly until you earn more time; you can still recover by exploring or fighting. Your balance and discovered areas are saved in the world. Resetting the challenge clears both.

## Controls

- /timebank opens the dark settings screen, also available through Mod Hub, Mod Menu, or an unbound key in Options > Controls.
- Use the **Run challenge** toggle to start, pause, or resume.
- /timebank start and /timebank stop start and stop the challenge from the server console or as an operator.
- /timebank status shows the challenge status.

The challenge starts stopped. Settings and progress are saved separately for each world. On a dedicated server, only operators can change the challenge settings.

## Building

Use JDK 25. Run ./gradlew build here for 26.3, or in 26.4/ for 26.4. Run ./selftest.sh for unit tests.
