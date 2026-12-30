# Shared Health With Animals

Hurting passive animals hurts you, while feeding them restores some of your health.

A Fabric gameplay challenge for Minecraft **26.3** and **26.4**, by GLCHD and Grok. Works in singleplayer and on a server that has this mod installed. Players connecting to a dedicated server should also install the mod to use its settings screen and HUD.

## How to play

Hurting a passive animal transfers part of its damage back to you, marked by a red particle link. Feed an animal its normal food to restore your health through a colored healing link. Only food actually consumed in survival counts, and each animal has a healing cooldown. Environment damage can optionally be shared too. Animals are never revealed through walls.

## Controls

- /animalhealth opens the dark settings screen, also available through Mod Hub, Mod Menu, or an unbound key in Options > Controls.
- Use the **Run challenge** toggle to start, pause, or resume.
- /animalhealth start and /animalhealth stop start and stop the challenge from the server console or as an operator.
- /animalhealth status shows the challenge status.

The challenge starts stopped. Settings and progress are saved separately for each world. On a dedicated server, only operators can change the challenge settings.

## Building

Use JDK 25. Run ./gradlew build here for 26.3, or in 26.4/ for 26.4. Run ./selftest.sh for unit tests.
