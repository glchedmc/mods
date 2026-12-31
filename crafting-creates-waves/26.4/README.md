# Crafting Creates Energy Waves

Crafting items releases energy based on the ingredients, attracting mobs or granting a short bonus for useful creations.

A Fabric gameplay challenge for Minecraft **26.3** and **26.4**, by GLCHD and Grok. Works in singleplayer and on a server that has this mod installed. Players connecting to a dedicated server should also install the mod to use its settings screen and HUD.

## How to play

Crafting in your inventory or at a crafting table releases a visible energy wave. More and rarer ingredients create stronger waves. Tools grant haste, armor grants resistance, weapons grant strength, travel items grant speed, and crafted food grants regeneration. Every wave also builds crafting noise; basic items produce the most noise. When the noise meter fills, nearby hostile mobs come toward you. Defeating hostile mobs reduces crafting noise, so prepare useful gear before crafting large amounts of building materials.

## Controls

- /craftingwaves opens the dark settings screen, also available through Mod Hub, Mod Menu, or an unbound key in Options > Controls.
- Use the **Run challenge** toggle to start, pause, or resume.
- /craftingwaves start and /craftingwaves stop start and stop the challenge from the server console or as an operator.
- /craftingwaves status shows the challenge status.

The challenge starts stopped. Settings and progress are saved separately for each world. On a dedicated server, only operators can change the challenge settings.

## Building

Use JDK 25. Run ./gradlew build here for 26.3, or in 26.4/ for 26.4. Run ./selftest.sh for unit tests.
