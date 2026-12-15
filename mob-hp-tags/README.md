# Mob Health Tags

Shows health tags on **every** mob, not just already‑named ones.

Split out from `playerinspector` so this experiment can’t put that confirmed‑working mod at risk.

## What it does

Every living mob gets a floating name tag like:

`Zombie 20`

The number is the mob’s current health. Named mobs still show their real custom name; the health just gets added alongside it. Unnamed mobs get a fallback name so they can use the same rendering path as already‑named ones.

You can toggle the whole feature on and off in‑game, so it’s easy to compare “vanilla” versus “health tags everywhere.”

## How it works (tech notes)

- `LivingEntityRendererMixin` overrides the renderer‑level “should show name” check so the renderer is always allowed to draw a name tag when our feature is enabled.
- `EntityMixin` updates the entity’s own “source of truth” for naming:
  - Makes previously unnamed mobs claim they have a custom name.
  - Marks that custom name as visible.
  - Provides a fallback `Component` that combines the mob’s display name with its current health (e.g., `Zombie 20`).
- Real named entities are left alone: if a mob already has a custom name, the mod uses that and just adds the health part without clobbering the real name.

By pushing everything through the same code path vanilla already uses for genuine name tags, we don’t have to guess at low‑level GPU submission or touch `NameTagFeatureRenderer` directly.

## Controls

**K** toggles the feature on and off (different key from `playerinspector`’s **J**, so both mods can run side by side without conflict).

## Building

Same as the other projects: open in IntelliJ, run `./gradlew build`, then drop the built jar into your `mods` folder.
