package dev.glchd.toolsnap;

import dev.glchd.toolsnap.ui.ThemedScreen;
import net.minecraft.client.gui.screens.Screen;
import org.jspecify.annotations.Nullable;

public class ToolSnapScreen extends ThemedScreen {
	public ToolSnapScreen(@Nullable Screen parent) {
		super("Auto Tool Switch", parent);
	}

	@Override
	protected String subtitle() {
		return "auto-switches to the right tool when you start mining";
	}

	@Override
	protected int preferredHeight() {
		return 380;
	}

	@Override
	protected void build() {
		ToolSnapConfig c = ToolSnapConfig.get();
		master(() -> c.enabled, v -> c.enabled = v, "Master switch (" + ToolSnapMod.TOGGLE.getTranslatedKeyMessage().getString() + ")");

		var types = section("TOOL TYPES");
		toggle(types, "Pickaxes", () -> c.allowPickaxe, v -> c.allowPickaxe = v,
			"Switch to a pickaxe when it is the best tool for the block.");
		toggle(types, "Axes", () -> c.allowAxe, v -> c.allowAxe = v,
			"Switch to an axe when it is the best tool for the block.");
		toggle(types, "Shovels", () -> c.allowShovel, v -> c.allowShovel = v,
			"Switch to a shovel when it is the best tool for the block.");
		toggle(types, "Hoes", () -> c.allowHoe, v -> c.allowHoe = v,
			"Switch to a hoe for crops, leaves and other hoe-mineable blocks when it is faster.");
		toggle(types, "Swords", () -> c.allowSword, v -> c.allowSword = v,
			"Switch to a sword for cobwebs when it is the best tool.");
		toggle(types, "Shears", () -> c.allowShears, v -> c.allowShears = v,
			"Switch to shears for leaves, wool and similar blocks.");
		toggle(types, "Sword when attacking mobs", () -> c.swordOnAttack, v -> c.swordOnAttack = v,
			"When you punch a mob or player, switch to your best sword first. Off by default, and it never starts an attack on its own.");
		note(types, "Only the tool types you enable here will be switched to. There is no per-item whitelist or blacklist.");

		var ench = section("ENCHANTMENTS");
		segmented(ench, "Preference", new String[]{"Ignore", "Silk Touch", "Fortune"},
			() -> c.enchantPrefer, v -> c.enchantPrefer = v,
			"Used as a tie-break when two tools mine at the same speed. Ignore keeps whatever is fastest.");
		toggle(ench, "Always Silk Touch for glass", () -> c.alwaysSilkGlass, v -> c.alwaysSilkGlass = v,
			"Prefer a Silk Touch tool on glass and glass panes, even if the preference above is Fortune or Ignore.");
		toggle(ench, "Always Silk Touch for ender chests", () -> c.alwaysSilkEnderChest, v -> c.alwaysSilkEnderChest = v,
			"Prefer Silk Touch on ender chests so they drop the chest instead of obsidian.");
		toggle(ench, "Always Silk Touch for ores", () -> c.alwaysSilkOres, v -> c.alwaysSilkOres = v,
			"Prefer Silk Touch on ores instead of Fortune. Off by default.");

		var swap = section("SWITCHING");
		toggle(swap, "Pull from inventory", () -> c.swapFromInventory, v -> c.swapFromInventory = v,
			"If the best tool is not in your hotbar, swap it into a hotbar slot with a normal inventory click. Works on servers. Skipped if a container screen is open.");
		segmented(swap, "Target slot", new String[]{"Current", "Fixed", "First empty"},
			() -> c.targetMode, v -> c.targetMode = v,
			"Where an inventory tool is placed: the slot you are mining with, a chosen hotbar slot, or the first empty hotbar slot.");
		slider(swap, "Fixed slot", 1, 9, 1, () -> c.fixedSlot, v -> c.fixedSlot = (int) v, "",
			"Hotbar slot used when Target slot is Fixed. 1 is the leftmost slot.");
		toggle(swap, "Only pull into an empty slot", () -> c.onlyPullIfEmpty, v -> c.onlyPullIfEmpty = v,
			"When on, do not overwrite whatever is already in the target slot. Off by default, so a tool, weapon, or block in that slot is swapped into the inventory to make room.");
		slider(swap, "Switch delay", 0, 10, 1, () -> c.switchDelay, v -> c.switchDelay = (int) v, " ticks",
			"Wait this many ticks of mining before switching. 0 switches as soon as you start breaking a block.");
		toggle(swap, "Switch back after mining", () -> c.switchBack, v -> c.switchBack = v,
			"After you stop mining, return to the hotbar slot you had selected before. Does not move the tool back into your inventory.");
		slider(swap, "Switch-back delay", 0, 40, 1, () -> c.switchBackDelay, v -> c.switchBackDelay = (int) v, " ticks",
			"How long to wait after you stop mining before switching back. 0 is immediate.");

		var prot = section("PROTECTION");
		slider(prot, "Min durability", 0, 100, 1, () -> c.minDurability, v -> c.minDurability = (int) v, "",
			"Skip tools with this many durability points or fewer remaining. 0 turns the threshold off.");
		toggle(prot, "Never use last-durability tools", () -> c.neverUseLastDurability, v -> c.neverUseLastDurability = v,
			"Skip a tool if the next use would break it.");
		toggle(prot, "Hold sneak to bypass", () -> c.sneakBypass, v -> c.sneakBypass = v,
			"Do not auto-switch while you are sneaking.");
		toggle(prot, "Don't swap weapons in combat", () -> c.protectWeaponInCombat, v -> c.protectWeaponInCombat = v,
			"Only applies when you are attacking a mob or player, and only if Sword when attacking mobs is off, so a held weapon is not swapped away mid-hit. This never stops a tool switch while you are mining a block.");
		toggle(prot, "Disable in Creative", () -> c.disableInCreative, v -> c.disableInCreative = v,
			"Do nothing while you are in Creative mode.");

		var clutch = section("CLUTCH");
		toggle(clutch, "Water bucket clutch", () -> c.clutchEnabled, v -> c.clutchEnabled = v,
			"When you are falling far enough to take damage, switch to a water bucket so you can place it yourself. It never places the water for you.");
		slider(clutch, "Fall distance", 2, 20, 1, () -> c.clutchFallDistance, v -> c.clutchFallDistance = (int) v, " blocks",
			"Start switching once you have fallen this far. Default 4 is enough to take fall damage. Does nothing in water, while gliding, in Creative, or with Slow Falling.");
		toggle(clutch, "Switch back after landing", () -> c.clutchSwitchBack, v -> c.clutchSwitchBack = v,
			"After you land, enter water, or otherwise stop falling, return to the hotbar slot you had before the clutch. On by default.");
		note(clutch, "A water bucket already in the hotbar is selected instantly. If it is only in your inventory, it is SWAP-clicked into the slot you are holding, instantly. After you place the water, Hotbar Refill can restock that slot with another bucket.");

		var hud = section("HUD");
		toggle(hud, "Show notice when it switches", () -> c.showHud, v -> c.showHud = v,
			"A short gold label with the tool's name after each switch.");
		color(hud, "Color", () -> c.hudColor, v -> c.hudColor = v & 0xFFFFFF, 0xF4C14D, "Accent color of the notice.");
		slider(hud, "Size", 50, 300, 5, () -> Math.round(c.hudSize * 100), v -> c.hudSize = (float) (v / 100.0), " %", null);
		slider(hud, "Position X", 0, 800, 2, () -> c.hudX, v -> c.hudX = (int) v, " px", null);
		slider(hud, "Position Y", 0, 450, 2, () -> c.hudY, v -> c.hudY = (int) v, " px", null);
		toggle(hud, "Sound on switch", () -> c.playSound, v -> c.playSound = v,
			"Play a short pickup sound when a tool is selected.");

		var keys = section("KEYS");
		keyInfo(keys, "Toggle this mod", ToolSnapMod.TOGGLE);
		keyInfo(keys, "Open this menu", ToolSnapMod.OPEN_MENU);
		note(keys, "You can also open this menu from Mod Hub (F8) or Mod Menu.");
	}

	@Override
	protected void save() {
		ToolSnapConfig.save();
	}

	@Override
	protected String footerLeft() {
		return ToolSnapMod.TOGGLE.getTranslatedKeyMessage().getString() + " toggles   ·   " + ToolSnapMod.OPEN_MENU.getTranslatedKeyMessage().getString() + " menu   ·   Esc";
	}

	@Override
	protected String footerRight() {
		return ToolSnapConfig.get().enabled ? "on" : "off";
	}
}
