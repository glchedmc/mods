package dev.glchd.elytrahud;

import dev.glchd.elytrahud.ui.ThemedScreen;
import net.minecraft.client.gui.screens.Screen;
import org.jspecify.annotations.Nullable;

public class ElytraScreen extends ThemedScreen {
	public ElytraScreen(@Nullable Screen parent) {
		super("Elytra Flight HUD", parent);
	}

	@Override
	protected String subtitle() {
		return "speed, altitude and crash warning";
	}

	@Override
	protected void build() {
		ElytraConfig c = ElytraConfig.get();
		master(() -> c.enabled, v -> c.enabled = v, "Master switch (" + ElytraMod.TOGGLE.getTranslatedKeyMessage().getString() + ")");

		var hud = section("HUD");
		toggle(hud, "Only while gliding", () -> c.onlyWhenGliding, v -> c.onlyWhenGliding = v, "Hide the panel when you are on the ground");
		toggle(hud, "Speed", () -> c.showSpeed, v -> c.showSpeed = v, "Blocks per second");
		toggle(hud, "Altitude", () -> c.showAltitude, v -> c.showAltitude = v, "Y level and height above the ground below you");
		toggle(hud, "Pitch", () -> c.showPitch, v -> c.showPitch = v, null);
		toggle(hud, "Durability", () -> c.showDurability, v -> c.showDurability = v, "The equipped glider's remaining durability");
		toggle(hud, "Firework count", () -> c.showFireworks, v -> c.showFireworks = v, "Rockets in your inventory, including the offhand");
		slider(hud, "Opacity", 20, 100, 5, () -> Math.round(c.hudOpacity * 100), v -> c.hudOpacity = (float) (v / 100.0), " %", null);
		slider(hud, "Position X", 0, 800, 2, () -> c.hudX, v -> c.hudX = (int) v, " px", null);
		slider(hud, "Position Y", 0, 450, 2, () -> c.hudY, v -> c.hudY = (int) v, " px", null);
		color(hud, "Accent", () -> c.accentColor, v -> c.accentColor = v & 0xFFFFFF, 0x4F8CFF, null);
		color(hud, "Good", () -> c.okColor, v -> c.okColor = v & 0xFFFFFF, 0x60F070, null);

		var crash = section("CRASH WARNING");
		toggle(crash, "Predict collisions", () -> c.showCrashWarning, v -> c.showCrashWarning = v,
			"Simulates a few ticks of flight and warns if you would hit the ground or a wall");
		slider(crash, "Look-ahead", 4, 40, 1, () -> c.predictTicks, v -> c.predictTicks = (int) v, " ticks", "20 ticks is one second");
		color(crash, "Warning color", () -> c.warnColor, v -> c.warnColor = v & 0xFFFFFF, 0xFF4A40, null);

		var keys = section("KEYS");
		keyInfo(keys, "Toggle this mod", ElytraMod.TOGGLE);
		note(keys, "Open this menu from Mod Hub (F8) or Mod Menu.");
	}

	@Override
	protected void save() {
		ElytraConfig.save();
	}

	@Override
	protected String footerLeft() {
		return ElytraMod.TOGGLE.getTranslatedKeyMessage().getString() + " toggles   ·   Esc";
	}

	@Override
	protected String footerRight() {
		return ElytraConfig.get().enabled ? "on" : "off";
	}
}
