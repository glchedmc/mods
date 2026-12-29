# Repeated Blocks Awaken Mobs

Breaking the same kind of block over and over builds up energy until a hostile mob bursts out. Switch block types to calm it down.

A Fabric gameplay challenge for Minecraft **26.3** and **26.4**, by GLCHD and Grok. Works in singleplayer and on a server that has this mod installed. Players connecting to a dedicated server should also install the mod to use its settings screen and HUD.

## How to play

Breaking the same kind of block repeatedly fills a repetition meter. When it fills, a hostile mob named after that block awakens. Breaking a different kind of block resets the meter. The Nether and the End spawn different mobs. A limit on nearby awakened mobs keeps the challenge manageable.

## Controls

- /repeatedblocks opens the dark settings screen, also available through Mod Hub, Mod Menu, or an unbound key in Options > Controls.
- Use the **Run challenge** toggle to start, pause, or resume.
- /repeatedblocks start and /repeatedblocks stop start and stop the challenge from the server console or as an operator.
- /repeatedblocks status shows the challenge status.

The challenge starts stopped. Settings and progress are saved separately for each world. On a dedicated server, only operators can change the challenge settings.

## Building

Use JDK 25. Run ./gradlew build here for 26.3, or in 26.4/ for 26.4. Run ./selftest.sh for unit tests.
