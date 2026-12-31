# Inventory Items Redistribute

Your inventory gradually shifts items between hotbar and storage, while locked favorite slots remain stable.

A Fabric gameplay challenge for Minecraft **26.3** and **26.4**, by GLCHD and Grok. Works in singleplayer and on a server that has this mod installed. Players connecting to a dedicated server should also install the mod to use its settings screen and HUD.

## How to play

After a two-second warning, stacks move between your hotbar and main inventory. Items are swapped as whole stacks, so nothing is lost. By default the first two hotbar slots, your currently selected slot, and renamed items stay in place. Change the favorite-slot count or other locking rules in the settings menu. Armor and offhand slots never move, and shifting pauses while you have a container open.

## Controls

- /inventorygravity opens the dark settings screen, also available through Mod Hub, Mod Menu, or an unbound key in Options > Controls.
- Use the **Run challenge** toggle to start, pause, or resume.
- /inventorygravity start and /inventorygravity stop start and stop the challenge from the server console or as an operator.
- /inventorygravity status shows the challenge status.

The challenge starts stopped. Settings and progress are saved separately for each world. On a dedicated server, only operators can change the challenge settings.

## Building

Use JDK 25. Run ./gradlew build here for 26.3, or in 26.4/ for 26.4. Run ./selftest.sh for unit tests.
