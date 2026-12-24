# 3D Items

A client-only Fabric mod that makes items look genuinely 3D. Version 1.1.0.

## What it does

- **Custom 3D models (204 items)** built from real vanilla textures:
  - Buckets & Mob Buckets (12): bucket, water, lava, milk and powder snow buckets, plus axolotl (pink axolotl peeking out of the water), tadpole, cod, salmon, pufferfish, tropical fish and sulfur cube buckets. Fish clearly poke out above the bucket rim.
  - Boats & Chest Boats (22): every wood type including pale oak and poplar, plus the bamboo raft. Chest boats and the bamboo chest raft carry a 3D chest with a latch.
  - Mace & Tools: a chunky Heavy Core head with iron studs on a Breeze Rod handle, plus 3D trident, bow, crossbow, brush, spyglass, shears, fishing rod and other tools.
  - Minecarts (5): minecart, chest, furnace, hopper and TNT minecarts.
  - Potions & Bottles (8): potion, splash potion, lingering potion, glass bottle, honey bottle, experience bottle, dragon's breath and ominous bottle. Potion colours keep the vanilla tint.
  - Hero items (156): lanterns, campfires, torches, brewing stand, cauldron, hopper, bell, compass, recovery compass, clock, totem of undying, ender pearl, eye of ender, apples, bread, cooked beef, gems, ingots, books, cake, bundles, music discs, chains, frames, paintings, armor stands, signs, hanging signs, doors (solid doors get a raised frame trim and a 3D handle), beds and more.
- **Falling reactions (24 falling variants)**: while you are falling, chests (normal, trapped, ender and all copper chests), every chest boat and the bamboo chest raft, and the chest minecart fling their lids wide open and show a screaming mouth with teeth. They play a comical scream when the fall starts while you hold one. The axolotl in an axolotl bucket goes wide-eyed. Everything goes back to normal when you land, with a short hold so the pose does not flicker.
- **Universal 3D thickness** for every other flat item, with a 3D Thickness slider from 1.0x to 3.5x (default 1.8x).
- Toggles in the settings apply immediately, with no resource reload.

## Controls

- `/3ditems` or `/3ditems settings` opens the settings screen.
- An unbound key (Options > Controls > 3D Items) also opens the settings.
- Mod Menu and Mod Hub can toggle or configure the mod.

## Settings

Master toggle, custom 3D models toggle, category toggles (Buckets & Mob Buckets, Boats & Chest Boats, Mace & Tools, Minecarts, Potions & Bottles, Hero Items), Falling Reactions and Chest Fall Scream Sound toggles, universal thickness toggle and slider, and where to apply (Inventory/GUI, Hand/Ground/Item Frames). Saved in `config/items3d.json`.

## Versions

- `items3d-1.1.0+mc26.3.jar` for Minecraft 26.3
- `26.4/`: `items3d-1.1.0+mc26.4.jar` for Minecraft 26.4

Requires Fabric Loader and Fabric API. The model generator is `tools/gen_models.py`.

Authors: GLCHD, Grok. License: MIT.
