# Holiday Cosmetics

A client-side 3D holiday wardrobe for Minecraft 26.3 and 26.4. It only draws on your own screen, so it works on any server. Authors: GLCHD, Grok.

## Cosmetics (mix and match)
- **Christmas Sweater** - full-overlay 3D festive knit sweater wrapping the torso and sleeves with knit bands and a pixel-art Christmas tree motif.
- **Santa Hat** - red cone seated flush on the head with white fur trim and a fluffy white pom-pom. The hat color and trim color can be changed.
- **Reindeer Antlers** - chunky sculpted 3D cuboid antlers attached to the head, with an optional glowing red Rudolph nose.
- **Frost Halo** - an icy ring that slowly rotates and bobs above the head. It blends between the halo color and a sparkle color.
- **Candy Cane Wings** - striped wings on the back that sway when idle and flap more when you walk, sprint, jump or fly.
- **Festive Scarf** - a striped scarf around the neck with two trailing ends that sway.
- **Snowflake Trail** - snowflakes and sparkles behind players who are moving (walking, sprinting or flying), with a density slider.

Each cosmetic follows the player's head or body rotation. You can choose **Show on self** (third person only, so cosmetics never block the first-person view) and **Show on other players**. Both only change what you see on your own screen.

## Commands
- `/cosmetics` or `/holidaycosmetics` - open the wardrobe and settings screen
- `/cosmetics toggle` - turn all cosmetics on or off
- `/cosmetics preset <santa|reindeer|angel|all|off>` - apply a preset
- `/cosmetics trail` - turn the Snowflake Trail on or off

The screen also opens from Mod Hub, Mod Menu, or an unbound key.

Presets: Santa (hat + sweater + scarf), Reindeer (antlers with Rudolph nose + sweater + scarf), Winter Angel (halo + wings + trail), All On, All Off.

## Settings (config/holiday_cosmetics.json)
Master switch, a toggle for each cosmetic, Rudolph nose, show on self, show on other players, scale (0.5-2x), height offset (-0.5 to 0.5 blocks), trail density, animation speed, and colors for the hat and trim, antlers, nose, halo and its sparkle, wings and stripes, and scarf and stripes.

## Build
`./gradlew build` (Java 25). `./selftest.sh` runs the plain-Java self-tests. The 26.4 build is in `26.4/`.
