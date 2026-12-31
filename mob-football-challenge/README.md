# Mob Football Challenge

Attacks knock a glowing ball around; hit the ball into hostile mobs to damage them, and keep it away from goals where mobs score against you.

A Fabric gameplay challenge for Minecraft **26.3** and **26.4**, by GLCHD and Grok. Works in singleplayer and on a server that has this mod installed. Players connecting to a dedicated server should also install the mod to use its settings screen and HUD.

## How to play

When hostile mobs are nearby, a glowing ball and a mob goal appear. Walk into the ball to kick it in your movement direction, or attack a hostile mob while near the ball to send it toward that mob. The ball damages hostile mobs and can bounce between several of them. Nearby mobs also try to kick the ball into their goal; if they score, you take damage. A resting ball and its goal reset periodically.

## Controls

- /mobfootball opens the dark settings screen, also available through Mod Hub, Mod Menu, or an unbound key in Options > Controls.
- Use the **Run challenge** toggle to start, pause, or resume.
- /mobfootball start and /mobfootball stop start and stop the challenge from the server console or as an operator.
- /mobfootball status shows the challenge status.

The challenge starts stopped. Settings and progress are saved separately for each world. On a dedicated server, only operators can change the challenge settings.

## Building

Use JDK 25. Run ./gradlew build here for 26.3, or in 26.4/ for 26.4. Run ./selftest.sh for unit tests.
