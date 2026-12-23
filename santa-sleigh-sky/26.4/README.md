# Santa Sleigh Sky

A client-side Christmas sky show for Minecraft 26.3 and 26.4. It only draws on your own screen, so it works on any server. Authors: GLCHD, Grok.

## What it does
A 3D sculpted Santa sleigh (colored body, gold runners and trim, gift sack with presents, Santa figure) pulled by four animated reindeer (bobbing legs and antlers, Rudolph leading with a glowing red nose) flies smoothly across the sky above you. A sparkling golden and snowy trail follows the sleigh, and soft jingle bells play when it passes overhead.

## Controls
- `/santasleigh` - open the settings screen
- `/santasleigh fly` - send Santa across the sky right now
- `/santasleigh toggle` - turn flybys on or off
- Keys (unbound by default): Open Santa Sleigh Sky Settings, Santa Sleigh Fly Now
- Also opens from Mod Hub and Mod Menu.

## Settings (config/santasleigh.json)
Enable, Night only (default on), Fly Now! button, flyby frequency (0.5-60 min), speed (0.25-3x), height offset (-20 to 60 blocks), scale (0.5-3x), trail density (0-3x), jingle bell sound, and colors for the sleigh, trim and trail sparkle.

## Build
`./gradlew build` (Java 25). `./selftest.sh` runs the plain-Java self-tests. The 26.4 build is in `26.4/`.
