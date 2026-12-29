# Mobs Leave Changing Ground

Defeated mobs leave temporary patches of changed terrain that affect you and nearby mobs, depending on which mob you killed.

A Fabric gameplay challenge for Minecraft **26.3** and **26.4**, by GLCHD and Grok. Works in singleplayer and on a server that has this mod installed. Players connecting to a dedicated server should also install the mod to use its settings screen and HUD.

## How to play

Defeated hostile mobs temporarily change the natural ground around them:
- Zombies leave moss, which heals you and slows hostile mobs.
- Skeletons leave ice, which speeds up you and hostile mobs.
- Spiders and slimes leave slime, which makes you jump higher and slows hostile mobs.
- Creepers and fiery mobs leave magma, which damages both you and hostile mobs.
- End mobs and phantoms leave soul soil, which slows you and weakens hostile mobs.
- Other hostile mobs leave honey, which protects you and weakens hostile mobs.

The original blocks return afterward or when you stop the challenge.

## Controls

- /mobdeathground opens the dark settings screen, also available through Mod Hub, Mod Menu, or an unbound key in Options > Controls.
- Use the **Run challenge** toggle to start, pause, or resume.
- /mobdeathground start and /mobdeathground stop start and stop the challenge from the server console or as an operator.
- /mobdeathground status shows the challenge status.

The challenge starts stopped. Settings and progress are saved separately for each world. On a dedicated server, only operators can change the challenge settings.

## Building

Use JDK 25. Run ./gradlew build here for 26.3, or in 26.4/ for 26.4. Run ./selftest.sh for unit tests.
