# Unused Hotbar Items Fade

Hotbar items that go unused for too long become locked temporarily; rotate through different tools and supplies to keep them available.

A Fabric gameplay challenge for Minecraft **26.3** and **26.4**, by GLCHD and Grok. Works in singleplayer and on a server that has this mod installed. Players connecting to a dedicated server should also install the mod to use its settings screen and HUD.

## How to play

Every hotbar item slowly fades if you do not use it. Break blocks, attack, place, eat, or right-click with an item to refresh it. When an item fades it becomes locked for a short time, then automatically unlocks. Holding an item only slows its fading, so rotate between different tools and supplies. Locked items are never destroyed.

## Controls

- /fadinghotbar opens the dark settings screen, also available through Mod Hub, Mod Menu, or an unbound key in Options > Controls.
- Use the **Run challenge** toggle to start, pause, or resume.
- /fadinghotbar start and /fadinghotbar stop start and stop the challenge from the server console or as an operator.
- /fadinghotbar status shows the challenge status.

The challenge starts stopped. Settings and progress are saved separately for each world. On a dedicated server, only operators can change the challenge settings.

## Building

Use JDK 25. Run ./gradlew build here for 26.3, or in 26.4/ for 26.4. Run ./selftest.sh for unit tests.
