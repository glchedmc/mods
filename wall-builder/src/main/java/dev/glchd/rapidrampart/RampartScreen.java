package dev.glchd.rapidrampart;

import dev.glchd.rapidrampart.ui.ThemedScreen;
import net.minecraft.client.gui.screens.Screen;
import org.jspecify.annotations.Nullable;

public class RampartScreen extends ThemedScreen {
	private boolean needsRebuild;

	public RampartScreen(@Nullable Screen parent) {
		super("Wall Builder", parent);
	}

	@Override
	protected String subtitle() {
		return "click A, click B, it builds the wall";
	}

	@Override
	protected int preferredWidth() {
		return 540;
	}

	@Override
	protected int preferredHeight() {
		return 400;
	}

	private static Preset P() {
		return RampartConfig.get().active();
	}

	private void select(int delta) {
		RampartConfig c = RampartConfig.get();
		c.activePreset = Math.floorMod(c.activePreset + delta, c.presets.size());
		RapidRampartMod.clearSelection();
		needsRebuild = true;
	}

	@Override
	public void tick() {
		super.tick();
		if (needsRebuild) {
			needsRebuild = false;
			rebuildWidgets();
		}
	}

	@Override
	protected void build() {
		RampartConfig c = RampartConfig.get();
		master(() -> RapidRampartMod.buildMode, v -> {
			RapidRampartMod.buildMode = v;
			if (v && !RampartConfig.get().enabled) {
				RampartConfig.get().enabled = true;
				RampartConfig.save();
			}
			RapidRampartMod.clearSelection();
		}, "Build mode (" + RapidRampartMod.TOGGLE.getTranslatedKeyMessage().getString() + "). While on, right-clicking with a block in hand sets point A, then point B.");

		var pre = section("PRESET");
		int rowsN = (c.presets.size() + 1) / 2;
		row(pre, rowsN * 17 + 2, (g, x, y, w) -> {
			int cw = (w - 16 - 3) / 2;
			for (int i = 0; i < c.presets.size(); i++) {
				final int idx = i;
				Preset p = c.presets.get(i);
				int bx = x + 8 + (i % 2) * (cw + 3);
				int by = y + 1 + (i / 2) * 17;
				chip(g, bx, by, cw, 15, p.name, i == c.activePreset, () -> {
					c.activePreset = idx;
					RapidRampartMod.clearSelection();
					needsRebuild = true;
				}, p.shapeName() + (p.builtin ? " (built-in)" : " (custom)"));
			}
		});
		info(pre, "Active", () -> P().name + "  (" + (c.activePreset + 1) + "/" + c.presets.size() + ")");
		buttons(pre, new String[]{"< Prev", "Next >"}, new Runnable[]{() -> select(-1), () -> select(1)},
			new String[]{"Previous preset", "Next preset (also Numpad -)"});
		textField(pre, "Name", () -> P().name, v -> P().name = v.isBlank() ? "Custom" : v, "preset name", 24,
			"Rename the active preset. Built-in presets can be renamed and edited too.");
		buttons(pre, new String[]{"Save as new", "Delete", "Reset all"}, new Runnable[]{
			() -> {
				Preset copy = P().copy();
				copy.name = P().name + " copy";
				c.presets.add(copy);
				c.activePreset = c.presets.size() - 1;
				needsRebuild = true;
			},
			() -> {
				if (c.presets.size() > 1) {
					c.presets.remove(c.activePreset);
					c.activePreset = Math.max(0, c.activePreset - 1);
					needsRebuild = true;
				}
			},
			() -> {
				c.resetPresets();
				needsRebuild = true;
			}
		}, new String[]{
			"Copy the active preset into a new custom preset you can edit.",
			"Delete the active preset (the last one can't be deleted).",
			"Put back the 13 built-in presets and remove custom ones."
		});
		note(pre, "Every setting in the SHAPE card edits the active preset. Numpad - cycles presets in game and shows the name on the action bar.");

		var shape = section("SHAPE");
		segmented(shape, "Shape", new String[]{"Wall", "Line", "Bridge", "Floor"},
			() -> P().shape < 4 ? P().shape : -1, v -> P().shape = v,
			"Wall: A to B, N high. Line: straight 3D line A to B. Bridge: flat line at A's height. Floor: rectangle A to B.");
		segmented(shape, "", new String[]{"Pillar", "Box", "Stairs", "Around Me"},
			() -> P().shape >= 4 ? P().shape - 4 : -1, v -> P().shape = v + 4,
			"Pillar: column up from A. Box: room/box between A and B. Stairs: one step up or down per block toward B. Around Me: walls you in where you stand, one click.");
		slider(shape, "Height / layers", 0, 32, 1, () -> P().height, v -> P().height = (int) v, "",
			"Wall, Box and Pillar height in blocks; Floor layers. 0 means use point B's height (Wall/Box/Pillar). A Pillar with a height builds on one click.");
		slider(shape, "Thickness / width", 1, 7, 1, () -> P().thickness, v -> P().thickness = (int) v, "",
			"How thick a wall is, how wide a bridge, line or stairs is, or how wide a pillar is.");
		toggle(shape, "Hollow (outline only)", () -> P().hollow, v -> P().hollow = v,
			"Floor: only the border. Box: only the walls, plus floor/roof if on.");
		toggle(shape, "Box/Around Me: floor", () -> P().floor, v -> P().floor = v, "Also fill the bottom layer.");
		toggle(shape, "Box/Around Me: roof", () -> P().roof, v -> P().roof = v, "Also fill the top layer.");

		var axis = section("AXIS");
		segmented(axis, "Axis lock", Shapes.AXIS_NAMES, () -> c.axisLock, v -> c.axisLock = v,
			"Auto: walls, bridges and stairs snap to X or Z unless you aim clearly diagonal; lines also snap to Y; floors and boxes use both. X / Y / Z: always run along that axis from point A. Free: exactly A to B, any angle, including diagonals and 3D slopes.");
		toggle(axis, "Connected diagonals (mob-tight)", () -> c.connectDiagonals, v -> c.connectDiagonals = v,
			"Fill the corners of diagonal walls, lines and bridges so every block touches the next by a face and mobs can't slip through. Off: thinnest line, fewer blocks.");
		info(axis, "Current axis", () -> RapidRampartMod.axisLabel.isEmpty() ? "-" : RapidRampartMod.axisLabel);
		note(axis, "Works in every direction: +X/-X, +Z/-Z, up or down, negative coordinates, and A and B in any order. The active axis shows on the action bar while you aim point B.");

		var place = section("PLACING (SERVER SAFETY)");
		slider(place, "Placements per tick", 1, 8, 1, () -> c.placementsPerTick, v -> c.placementsPerTick = (int) v, "",
			"1 is the safest. Each extra placement in the same tick needs its own look packet, which strict anti-cheats can flag.");
		slider(place, "Delay between placements", 0, 20, 1, () -> c.delayTicks, v -> c.delayTicks = (int) v, " ticks",
			"Wait this many ticks after each placement. 1 tick = 10 blocks a second, 0 = 20 a second. Raise it if a server kicks or rubber-bands you.");
		segmented(place, "Rotate to each block", new String[]{"Off", "Silent", "Visible"}, () -> c.rotateMode, v -> c.rotateMode = v,
			"Silent: the server sees you look at each block but your camera stays put. Visible: your camera turns too. Off: no rotation (easier to flag).");
		slider(place, "Reach safety margin", 0, 2, 0.1, () -> c.reachMargin, v -> c.reachMargin = v, " blocks",
			"Only place blocks at least this far inside your max reach (4.5 blocks in Survival).");
		toggle(place, "Continue while walking", () -> c.continueWhileWalking, v -> c.continueWhileWalking = v,
			"Blocks out of reach wait until you walk closer. Off: the build ends when nothing left is in reach.");
		slider(place, "Give up after", 5, 300, 5, () -> c.stallTimeout, v -> c.stallTimeout = (int) v, " s",
			"Stop the build if nothing could be placed for this long.");
		toggle(place, "Swing hand", () -> c.swingHand, v -> c.swingHand = v, "Swing your arm on each placement like a normal click.");
		toggle(place, "Refill from inventory", () -> c.refillFromInventory, v -> c.refillFromInventory = v,
			"When your stack runs out, switch to the same block in your hotbar, or swap it in from your inventory with a normal click.");
		toggle(place, "Use any block when out", () -> c.refillAnyBlock, v -> c.refillAnyBlock = v,
			"When the block you started with is gone, keep building with any other full block you have.");
		toggle(place, "Don't click chests, doors, etc.", () -> c.avoidClickingInteractables, v -> c.avoidClickingInteractables = v,
			"Never place against a block that would open or toggle when clicked.");

		var filt = section("LIMITS");
		toggle(filt, "Replace grass and flowers", () -> c.replacePlants, v -> c.replacePlants = v,
			"Build over tall grass, flowers, snow layers and other replaceable plants. Off: leave gaps there.");
		toggle(filt, "Build through water and lava", () -> c.replaceFluids, v -> c.replaceFluids = v,
			"Place into water and lava (useful for bridges and walls in lakes).");
		note(filt, "Blocks that are already there are always skipped, never broken.");
		slider(filt, "Max blocks per build", 8, 4096, 8, () -> c.maxBlocks, v -> c.maxBlocks = (int) v, "",
			"Bigger shapes are refused and shown in red.");
		slider(filt, "Point B range", 6, 128, 2, () -> c.pointRange, v -> c.pointRange = (int) v, " blocks",
			"How far away you can aim point B. Placing still only happens within your normal reach.");

		var pv = section("PREVIEW");
		toggle(pv, "Show ghost preview", () -> c.showPreview, v -> c.showPreview = v, "Outline of the shape before you click point B.");
		color(pv, "Color", () -> c.previewColor, v -> c.previewColor = v & 0xFFFFFF, 0x55CCFF, "Preview color. Turns red when the shape is too big.");
		slider(pv, "Fill opacity", 0, 100, 5, () -> c.previewOpacity, v -> c.previewOpacity = (int) v, " %", "0 = outline only.");
		slider(pv, "Outline width", 1, 6, 0.5, () -> c.outlineWidth, v -> c.outlineWidth = (float) v, "", null);
		toggle(pv, "See through walls", () -> c.previewThroughWalls, v -> c.previewThroughWalls = v, "Draw the preview on top of terrain.");
		toggle(pv, "Show cursor block before point A", () -> c.showCursorBlock, v -> c.showCursorBlock = v,
			"In build mode, outline where point A would go.");
		toggle(pv, "Action bar messages", () -> c.actionBar, v -> c.actionBar = v, "Size and block count, progress and results above the hotbar.");
		toggle(pv, "Sounds", () -> c.sounds, v -> c.sounds = v, "Clicks when you set points and a chime when a build finishes.");

		var keys = section("KEYS");
		keyInfo(keys, "Build mode on/off", RapidRampartMod.TOGGLE);
		keyInfo(keys, "Next preset", RapidRampartMod.CYCLE);
		keyInfo(keys, "Preset wheel (hold)", RapidRampartMod.WHEEL);
		keyInfo(keys, "Cancel build", RapidRampartMod.CANCEL);
		keyInfo(keys, "Open this menu", RapidRampartMod.OPEN_MENU);
		note(keys, "Right-click air also cancels. Also opens from Mod Hub (F8) or Mod Menu.");
	}

	@Override
	protected void save() {
		RampartConfig.save();
	}

	@Override
	protected String footerLeft() {
		return RapidRampartMod.TOGGLE.getTranslatedKeyMessage().getString() + " build mode   ·   " + RapidRampartMod.CYCLE.getTranslatedKeyMessage().getString() + " preset   ·   Esc";
	}

	@Override
	protected String footerRight() {
		return (RapidRampartMod.buildMode ? "build mode on" : "off") + "  ·  " + P().name;
	}
}
