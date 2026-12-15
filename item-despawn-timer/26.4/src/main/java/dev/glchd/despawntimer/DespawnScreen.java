package dev.glchd.despawntimer;

import dev.glchd.despawntimer.ui.ThemedScreen;
import net.minecraft.client.gui.screens.Screen;
import org.jspecify.annotations.Nullable;

public class DespawnScreen extends ThemedScreen {
	public DespawnScreen(@Nullable Screen parent) {
		super("Item Despawn Timer", parent);
	}

	@Override
	protected String subtitle() {
		return "countdown above dropped items";
	}

	@Override
	protected void build() {
		DespawnConfig c = DespawnConfig.get();
		master(() -> c.enabled, v -> c.enabled = v, "Master switch (" + DespawnMod.TOGGLE.getTranslatedKeyMessage().getString() + ")");

		var show = section("DISPLAY");
		toggle(show, "Show item name", () -> c.showName, v -> c.showName = v, null);
		toggle(show, "Valuable items only", () -> c.valuableOnly, v -> c.valuableOnly = v,
			"Diamonds, netherite, enchanted items, uncommon-or-better rarity, plus your filter list");
		slider(show, "Radius", 8, 128, 4, () -> c.radius, v -> c.radius = (int) v, " blocks", "How far away labels are drawn");
		slider(show, "Lifetime", 60, 12000, 20, () -> c.lifetimeTicks, v -> c.lifetimeTicks = (int) v, " ticks",
			"Vanilla is 6000 ticks (5 minutes). Change this if a server uses a different despawn time.");
		slider(show, "Background opacity", 20, 100, 5, () -> Math.round(c.panelOpacity * 100), v -> c.panelOpacity = (float) (v / 100.0), " %", null);
		textField(show, "Always-include filter", () -> c.filterText, v -> c.filterText = v,
			"diamond, minecraft:elytra", 256, "Comma-separated item ids. Always shown, even when valuable-only is on.");

		var colors = section("COLORS");
		color(colors, "Plenty of time", () -> c.safeColor, v -> c.safeColor = v & 0xFFFFFF, 0x60F070, null);
		color(colors, "Running out", () -> c.warnColor, v -> c.warnColor = v & 0xFFFFFF, 0xFFD84A, null);
		color(colors, "About to despawn", () -> c.urgentColor, v -> c.urgentColor = v & 0xFFFFFF, 0xFF4A40, null);

		var keys = section("KEYS");
		keyInfo(keys, "Toggle this mod", DespawnMod.TOGGLE);
		note(keys, "Open this menu from Mod Hub (F8) or Mod Menu. Timers use the age your client has seen, which starts at 0 when an item first enters view.");
	}

	@Override
	protected void save() {
		DespawnConfig.save();
	}

	@Override
	protected String footerLeft() {
		return DespawnMod.TOGGLE.getTranslatedKeyMessage().getString() + " toggles   ·   Esc";
	}

	@Override
	protected String footerRight() {
		return DespawnConfig.get().enabled ? "on" : "off";
	}
}
