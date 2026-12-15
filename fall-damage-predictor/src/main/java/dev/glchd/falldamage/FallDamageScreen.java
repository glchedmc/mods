package dev.glchd.falldamage;

import dev.glchd.falldamage.ui.ThemedScreen;
import net.minecraft.client.gui.screens.Screen;
import org.jspecify.annotations.Nullable;

/** Fall Damage Predictor settings, in the Entity ESP style. */
public class FallDamageScreen extends ThemedScreen {
	public FallDamageScreen(@Nullable Screen parent) {
		super("Fall Damage Predictor", parent);
	}

	@Override
	protected String subtitle() {
		return "hearts you would lose from a fall";
	}

	@Override
	protected void build() {
		FallDamageConfig c = FallDamageConfig.get();
		master(() -> c.enabled, v -> c.enabled = v, "Master switch (" + FallDamageMod.TOGGLE.getTranslatedKeyMessage().getString() + ")");

		var panel = section("HUD");
		toggle(panel, "Show panel", () -> c.hudEnabled, v -> c.hudEnabled = v, "The info panel while you play");
		toggle(panel, "Anchor to crosshair", () -> c.crosshairEnabled, v -> c.crosshairEnabled = v,
			"Place the panel next to the crosshair; otherwise it sits near the top-left");
		toggle(panel, "Show looked-at block", () -> c.showLookTarget, v -> c.showLookTarget = v,
			"Also predict the fall if you dropped onto the block under your crosshair");
		toggle(panel, "Show when safe", () -> c.showSafe, v -> c.showSafe = v, "Keep the panel visible when the predicted damage is 0");
		slider(panel, "Background opacity", 20, 100, 5, () -> Math.round(c.panelOpacity * 100), v -> c.panelOpacity = (float) (v / 100.0), " %", null);
		slider(panel, "Offset X", -200, 200, 2, () -> c.panelOffsetX, v -> c.panelOffsetX = (int) v, " px", "Distance right of the anchor");
		slider(panel, "Offset Y", -150, 150, 2, () -> c.panelOffsetY, v -> c.panelOffsetY = (int) v, " px", "Distance below the anchor");

		var colors = section("COLORS");
		color(colors, "Safe (0 hearts)", () -> c.safeColor, v -> c.safeColor = v & 0xFFFFFF, 0x60F070, null);
		color(colors, "Warning", () -> c.warnColor, v -> c.warnColor = v & 0xFFFFFF, 0xFFD84A, "Mid damage");
		color(colors, "Lethal", () -> c.lethalColor, v -> c.lethalColor = v & 0xFFFFFF, 0xFF4A40, "Would kill you from your current health");
		color(colors, "Accent", () -> c.accentColor, v -> c.accentColor = v & 0xFFFFFF, 0x4F8CFF, null);

		var keys = section("KEYS");
		keyInfo(keys, "Toggle this mod", FallDamageMod.TOGGLE);
		note(keys, "Open this menu from Mod Hub (F8) or Mod Menu.");
	}

	@Override
	protected void save() {
		FallDamageConfig.save();
	}

	@Override
	protected String footerLeft() {
		return FallDamageMod.TOGGLE.getTranslatedKeyMessage().getString() + " toggles   ·   Esc";
	}

	@Override
	protected String footerRight() {
		return FallDamageConfig.get().enabled ? "on" : "off";
	}
}
