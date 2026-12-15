# Chaos Tools

A Fabric mod for Minecraft Java **26.3** and **26.4** that adds **11 custom enchantments** with deep, chaotic mechanics. Everything is an enchantment on normal vanilla items, so there is no custom art.

**This is NOT a client-only mod.** The enchantments run on the server: in singleplayer and on a LAN world you host it just works, and on a multiplayer server the mod has to be installed on the server (players need it too only if they want the config menu). The mod uses Minecraft's data-driven enchantment system: each enchantment is a JSON file in a datapack inside the mod (`data/chaostools/enchantment/`), with server-side code hooks for the behavior.

- Mod id: `chaostools`, version 1.0.0, authors GLCHD and Grok
- Needs Fabric Loader 0.20.1+, Fabric API, Java 25
- Mod Menu and Mod Hub (F8) are optional and give you the config menu
- Config file: `config/chaos-tools.json` (a master switch plus one on/off per enchantment). Dedicated servers edit this file by hand.

## The 11 enchantments

| Enchantment | Goes on | Levels | What it does |
|---|---|---|---|
| **Debt** | pickaxe, axe, shovel, hoe, shears | 1-50 | A curse. At level N you need N banked credits from mining worthless blocks (dirt, sand, gravel, mud, podzol, grass) before you may mine one valuable block. While you hold the tool "in the hole" your hunger slowly drains. |
| **Permit** | mining tools | 1-10 | Every block break is a dice roll, approved or denied. Chance is 55% + 4% per level, capped at 95%. |
| **Diet** | melee weapons | 1-10 | Every hit shrinks the target (0.03 x level scale per hit, floor 0.15). A kill drops only a single item. |
| **Consequence** | compass | 1-5 | Right-click points the compass at the nearest hostile mob within 32 blocks, but wakes every hostile within 8 + 4 x level blocks and sends them after you. |
| **Gravity** | pickaxes | 1-3 | *New.* Mined blocks' drops fly straight to you, and the blocks above the hole (2 x level + 1 blocks) fall down. |
| **Echo** | melee weapons | 1-3 | *New.* Every hit repeats 0.8 seconds later as an echo hit for 50% / 70% / 90% of the damage. |
| **Tariff** | chestplates | 1-3 | *New.* Melee attackers take 20% x level of the damage back, and their weapon loses 2 x level extra durability. |
| **Interest** | mining tools | 1-5 | *New.* Every block mined is a deposit. Every 20 blocks the tool pays out 5 + 5 x level experience. |
| **Rebound** | boots | 1-3 | *New.* No fall damage: you bounce back up instead (higher with level and fall height). Sneak to land normally. |
| **Collateral** | bows, crossbows | 1-3 | *New.* An arrow that kills a hostile mob also hurts every hostile mob around it (3 x level damage, radius 2 + 1.5 x level). |
| **Gamble** | mining tools | 1-5 | *New.* Every block is a coin flip: heads doubles the drops, tails deletes them. Heads chance is 50% + 5% per level, max 80%. |

### Design notes and assumptions

The original notes only described Debt, Permit, Diet and Consequence, plus a planned Gravity Pickaxe. The seven others were designed to fit the same style, and the exact numbers are my picks:

- Debt's hunger drain while "in the hole" was an assumption from the original notes and is kept.
- Gravity, Echo, Tariff, Interest, Rebound, Collateral and Gamble are new designs. The planned "echo shard items and blocks" were turned into the Echo enchantment, so the mod stays enchantment-only.
- Echo, Tariff and Collateral use a guard so their extra damage never triggers another echo, tariff or collateral.
- Consequence's needle is vanilla's Lodestone Tracker component, a snapshot of where the nearest hostile was when you clicked. It has a short cooldown.
- Debt, Permit and Gamble all hook block breaking and work together on one tool: Debt and Permit can deny the break first, then Gamble and Interest apply.

## How to get them in survival

- **Enchanting table**: every enchantment is in the enchanting table pool (it appears on tools, armor and books when it fits the item). The costs are tuned so the table gives low levels: Debt up to about 5, Permit and Diet up to about 8, the rest up to their max. Higher levels (Debt up to 50, Permit and Diet up to 10) come from anvils and commands.
- **Enchanted books**: Consequence is compass-only and compasses cannot be enchanted at a table, so get its book from the table, a librarian trade or loot, then combine it on an anvil.
- **Villager trades**: all 11 can appear as librarian books.
- **Loot**: all 11 can appear on random loot (chests and similar).

## Config menu

Open Mod Hub (F8) and click Settings on Chaos Tools, or use Mod Menu. It has a master switch and an on/off toggle per enchantment. The menu edits `config/chaos-tools.json` for your own game or LAN world. On a dedicated server, edit the file on the server.

## Building

```
./gradlew build
```

The jar lands in `build/libs/`. The build expects `libs/modmenu-api-stub.jar` (a compile-only stub of the Mod Menu API) and the Gradle wrapper jar, which are binary and not kept in this text-only folder; the ready-made jars are published with the repo releases. 26.3 is at the root of this folder and 26.4 is in `26.4/`. This mod has not been tested in game yet.

## License

MIT
