# Inventory Magnet Challenge

Dropped items are pulled toward you, but a full inventory creates a magnetic pulse that pulls hostile mobs toward you too.

A Fabric gameplay challenge for Minecraft **26.3** and **26.4**, by GLCHD and Grok. Works in singleplayer and on a server that has this mod installed. Players connecting to a dedicated server should also install the mod to use its settings screen and HUD.

## How to play

Dropped items nearby fly toward you. Items you throw yourself are left alone until their pickup delay ends. Once your inventory is nearly full, a red magnetic pulse repeatedly drags nearby hostile mobs toward you. Store items in a chest, discard unwanted items, or sneak to pause the magnet. Higher intensity makes overload pulses happen more often and pull mobs harder.

## Controls

- /inventorymagnet opens the dark settings screen, also available through Mod Hub, Mod Menu, or an unbound key in Options > Controls.
- Use the **Run challenge** toggle to start, pause, or resume.
- /inventorymagnet start and /inventorymagnet stop start and stop the challenge from the server console or as an operator.
- /inventorymagnet status shows the challenge status.

The challenge starts stopped. Settings and progress are saved separately for each world. On a dedicated server, only operators can change the challenge settings.

## Building

Use JDK 25. Run ./gradlew build here for 26.3, or in 26.4/ for 26.4. Run ./selftest.sh for unit tests.
