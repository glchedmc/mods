package mc.glched.crateglow;

import mc.glched.crateglow.ui.ThemedScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import org.jspecify.annotations.Nullable;

/** Chest ESP settings in the Entity ESP style. */
public class CrateGlowScreen extends ThemedScreen {
	public CrateGlowScreen(@Nullable Screen parent) {
		super("Chest ESP", parent);
	}

	@Override
	protected String subtitle() {
		return "storage outlines through walls";
	}

	@Override
	protected int preferredWidth() {
		return 420;
	}

	@Override
	protected int preferredHeight() {
		return 260;
	}

	@Override
	protected void build() {
		master(() -> CrateGlowConfig.enabled, v -> CrateGlowConfig.enabled = v, "Outlines (" + CrateGlowClient.toggleKey.getTranslatedKeyMessage().getString() + ")");

		Section gen = section("GENERAL");
		slider(gen, "Search radius", CrateGlowConfig.MIN_RADIUS, CrateGlowConfig.MAX_RADIUS, 1, () -> CrateGlowConfig.radius,
			v -> CrateGlowConfig.radius = (int) v, " blocks", "Only storage the client already has loaded is shown");
		slider(gen, "Line width", 0.5, 8, 0.5, () -> CrateGlowConfig.strokeWidth, v -> CrateGlowConfig.strokeWidth = (float) v, " px", null);
		toggle(gen, "Shulker dye colors", () -> CrateGlowConfig.shulkerDyeColors, v -> CrateGlowConfig.shulkerDyeColors = v,
			"Dyed shulker boxes glow in their own color");

		Section what = section("WHAT GLOWS");
		toggleColor(what, "Chests", () -> CrateGlowConfig.chests, v -> CrateGlowConfig.chests = v,
			() -> CrateGlowConfig.chestColor, v -> CrateGlowConfig.chestColor = v & 0xFFFFFF, 0xFFC14D, null);
		toggleColor(what, "Trapped chests", () -> CrateGlowConfig.trappedChests, v -> CrateGlowConfig.trappedChests = v,
			() -> CrateGlowConfig.trappedChestColor, v -> CrateGlowConfig.trappedChestColor = v & 0xFFFFFF, 0xFF5555, null);
		toggleColor(what, "Ender chests", () -> CrateGlowConfig.enderChests, v -> CrateGlowConfig.enderChests = v,
			() -> CrateGlowConfig.enderChestColor, v -> CrateGlowConfig.enderChestColor = v & 0xFFFFFF, 0xBB66FF, null);
		toggleColor(what, "Barrels", () -> CrateGlowConfig.barrels, v -> CrateGlowConfig.barrels = v,
			() -> CrateGlowConfig.barrelColor, v -> CrateGlowConfig.barrelColor = v & 0xFFFFFF, 0xE0A040, null);
		toggleColor(what, "Shulker boxes", () -> CrateGlowConfig.shulkers, v -> CrateGlowConfig.shulkers = v,
			() -> CrateGlowConfig.shulkerColor, v -> CrateGlowConfig.shulkerColor = v & 0xFFFFFF, 0x9A6BCC, "Swatch = color for undyed boxes");

		Section keys = section("KEYS");
		keyInfo(keys, "Open this menu", CrateGlowClient.menuKey);
		keyInfo(keys, "Toggle outlines", CrateGlowClient.toggleKey);
	}

	@Override
	protected void save() {
		CrateGlowConfig.save();
	}

	@Override
	protected boolean isOpenKey(KeyEvent event) {
		return CrateGlowClient.menuKey.matches(event);
	}

	@Override
	protected boolean extraKey(KeyEvent event) {
		if (CrateGlowClient.toggleKey.matches(event)) {
			CrateGlowConfig.enabled = !CrateGlowConfig.enabled;
			save();
			return true;
		}
		return false;
	}

	@Override
	protected String footerLeft() {
		return CrateGlowClient.menuKey.getTranslatedKeyMessage().getString() + " close   ·   " + CrateGlowClient.toggleKey.getTranslatedKeyMessage().getString() + " toggle   ·   Esc";
	}
}
