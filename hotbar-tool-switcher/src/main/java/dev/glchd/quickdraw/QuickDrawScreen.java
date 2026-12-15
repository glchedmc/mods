package dev.glchd.quickdraw;

import dev.glchd.quickdraw.ui.ThemedScreen;
import net.minecraft.client.gui.screens.Screen;
import org.jspecify.annotations.Nullable;

public class QuickDrawScreen extends ThemedScreen {
	public QuickDrawScreen(@Nullable Screen parent) {
		super("Hotbar Tool Switcher", parent);
	}

	@Override
	protected String subtitle() {
		return "auto-switch the best hotbar tool while mining or fighting";
	}

	@Override
	protected int preferredHeight() {
		return 360;
	}

	@Override
	protected void build() {
		QuickDrawConfig c = QuickDrawConfig.get();
		master(() -> c.enabled, v -> c.enabled = v, "Master switch (" + QuickDrawMod.TOGGLE.getTranslatedKeyMessage().getString() + ")");

		var behavior = section("BEHAVIOR");
		toggle(behavior, "Switch back after mining", () -> c.switchBack, v -> c.switchBack = v,
			"Return to the slot you were holding once you stop mining or attacking");
		toggle(behavior, "Swap to a sword or axe when attacking", () -> c.switchForCombat, v -> c.switchForCombat = v,
			"Picks the hotbar sword or axe with the highest damage per second");
		slider(behavior, "Protect tools below", 0, 90, 1, () -> c.minDurabilityPercent, v -> c.minDurabilityPercent = (int) v, " %",
			"Skip tools with less remaining durability than this. 0 turns the guard off");

		var loot = section("SILK TOUCH & FORTUNE");
		toggle(loot, "Prefer Fortune on ores", () -> c.preferFortuneOnOres, v -> c.preferFortuneOnOres = v,
			"Use a Fortune tool for ore blocks when one is in the hotbar");
		toggle(loot, "Prefer Silk Touch on fragile blocks", () -> c.preferSilkOnFragile, v -> c.preferSilkOnFragile = v,
			"Use Silk Touch for glass, ender chests, ice, leaves, glowstone and similar blocks");
		textField(loot, "Extra Fortune blocks", () -> c.extraFortuneBlocks, v -> c.extraFortuneBlocks = v,
			"minecraft:glowstone, #minecraft:coal_ores", 512,
			"Block IDs or tags to treat like ores. Separate with commas");
		textField(loot, "Extra Silk Touch blocks", () -> c.extraSilkBlocks, v -> c.extraSilkBlocks = v,
			"minecraft:ender_chest, #minecraft:leaves", 512,
			"Block IDs or tags to treat as fragile. Separate with commas");

		var lists = section("BLACKLISTS");
		textField(lists, "Tool blacklist", () -> c.toolBlacklist, v -> c.toolBlacklist = v,
			"minecraft:golden_pickaxe, #minecraft:hoes", 512,
			"Hotbar items Hotbar Tool Switcher will never switch to. IDs or item tags, comma-separated");
		textField(lists, "Block blacklist", () -> c.blockBlacklist, v -> c.blockBlacklist = v,
			"minecraft:crafting_table, #minecraft:logs", 512,
			"Do not auto-switch when mining these blocks. IDs or block tags, comma-separated");

		var keys = section("KEYS");
		keyInfo(keys, "Toggle this mod", QuickDrawMod.TOGGLE);
		note(keys, "Open this menu from Mod Hub (F8) or Mod Menu. Hotbar Tool Switcher only changes the selected hotbar slot; it never moves items from the rest of your inventory.");
	}

	@Override
	protected void save() {
		QuickDrawConfig.save();
	}

	@Override
	protected String footerLeft() {
		return QuickDrawMod.TOGGLE.getTranslatedKeyMessage().getString() + " toggles   ·   Esc";
	}

	@Override
	protected String footerRight() {
		return QuickDrawConfig.get().enabled ? "on" : "off";
	}
}
