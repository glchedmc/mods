# Weather Transforms Mobs

Rain, snow, and thunderstorms give hostile mobs different visible abilities.

A Fabric gameplay challenge for Minecraft **26.3** and **26.4**, by GLCHD and Grok. Works in singleplayer and on a server that has this mod installed. Players connecting to a dedicated server should also install the mod to use its settings screen and HUD.

## How to play

Weather changes nearby hostile mobs. In rain they heal and dash toward you. In snow they send out freezing bursts that slow you. During thunderstorms they fire electric arcs at visible players. Roofs protect mobs from the weather by default, so fighting underground keeps them normal. The Nether and End optionally cycle through normal, ember, and frost phases every minute, keeping the challenge active through the whole playthrough. No mob is permanently replaced, and electric effects do not start fires.

## Controls

- /weathermobs opens the dark settings screen, also available through Mod Hub, Mod Menu, or an unbound key in Options > Controls.
- Use the **Run challenge** toggle to start, pause, or resume.
- /weathermobs start and /weathermobs stop start and stop the challenge from the server console or as an operator.
- /weathermobs status shows the challenge status.

The challenge starts stopped. Settings and progress are saved separately for each world. On a dedicated server, only operators can change the challenge settings.

## Building

Use JDK 25. Run ./gradlew build here for 26.3, or in 26.4/ for 26.4. Run ./selftest.sh for unit tests.
