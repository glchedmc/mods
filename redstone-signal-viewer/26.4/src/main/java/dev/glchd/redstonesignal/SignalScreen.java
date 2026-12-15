package dev.glchd.redstonesignal;

import dev.glchd.redstonesignal.ui.ThemedScreen;
import net.minecraft.client.gui.screens.Screen;
import org.jspecify.annotations.Nullable;

public class SignalScreen extends ThemedScreen {
	public SignalScreen(@Nullable Screen parent) {
		super("Redstone Signal Viewer", parent);
	}

	@Override
	protected String subtitle() {
		return "signal strength, comparator mode and the power a block receives";
	}

	@Override
	protected void build() {
		SignalConfig c = SignalConfig.get();
		master(() -> c.enabled, v -> c.enabled = v, "Master switch (" + SignalMod.TOGGLE.getTranslatedKeyMessage().getString() + ")");

		var view = section("VIEW");
		toggle(view, "HUD card", () -> c.hudEnabled, v -> c.hudEnabled = v, "Details for the block you are looking at");
		toggle(view, "Nearby dust numbers", () -> c.showNearbyDust, v -> c.showNearbyDust = v, "Draw 0–15 on redstone dust around you");
		toggle(view, "Show unpowered dust", () -> c.showZeroDust, v -> c.showZeroDust = v, "Also label dust that is at power 0");
		toggle(view, "Received power on any block", () -> c.showReceivedOnAnyBlock, v -> c.showReceivedOnAnyBlock = v,
			"Show a card when a regular block is receiving a signal");
		slider(view, "Nearby radius", 4, 32, 1, () -> c.radius, v -> c.radius = (int) v, " blocks", null);
		slider(view, "Card opacity", 20, 100, 5, () -> Math.round(c.panelOpacity * 100), v -> c.panelOpacity = (float) (v / 100.0), " %", null);
		slider(view, "Label opacity", 20, 100, 5, () -> Math.round(c.labelOpacity * 100), v -> c.labelOpacity = (float) (v / 100.0), " %", null);
		slider(view, "Offset X", -200, 200, 2, () -> c.panelOffsetX, v -> c.panelOffsetX = (int) v, " px", "From the crosshair");
		slider(view, "Offset Y", -150, 150, 2, () -> c.panelOffsetY, v -> c.panelOffsetY = (int) v, " px", null);

		var colors = section("COLORS");
		color(colors, "Accent", () -> c.accentColor, v -> c.accentColor = v & 0xFFFFFF, 0xFF4A40, null);
		color(colors, "Low power", () -> c.lowColor, v -> c.lowColor = v & 0xFFFFFF, 0x8A8A8A, "Power 0");
		color(colors, "Mid power", () -> c.midColor, v -> c.midColor = v & 0xFFFFFF, 0xFFD84A, "Power 7");
		color(colors, "High power", () -> c.highColor, v -> c.highColor = v & 0xFFFFFF, 0xFF4A40, "Power 15");

		var keys = section("KEYS");
		keyInfo(keys, "Toggle this mod", SignalMod.TOGGLE);
		note(keys, "Open this menu from Mod Hub (F8) or Mod Menu.");
	}

	@Override
	protected void save() {
		SignalConfig.save();
	}

	@Override
	protected String footerLeft() {
		return SignalMod.TOGGLE.getTranslatedKeyMessage().getString() + " toggles   ·   Esc";
	}

	@Override
	protected String footerRight() {
		return SignalConfig.get().enabled ? "on" : "off";
	}
}
