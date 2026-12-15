package dev.glchd.combatclock;

import dev.glchd.combatclock.ui.ThemedScreen;
import net.minecraft.client.gui.screens.Screen;
import org.jspecify.annotations.Nullable;

public class ClockScreen extends ThemedScreen {
	public ClockScreen(@Nullable Screen parent) {
		super("Attack Cooldown Indicator", parent);
	}

	@Override
	protected String subtitle() {
		return "attack cooldown, full-charge damage and combat hints";
	}

	@Override
	protected int preferredHeight() {
		return 380;
	}

	@Override
	protected void build() {
		ClockConfig c = ClockConfig.get();
		master(() -> c.enabled, v -> c.enabled = v, "Master switch (" + ClockMod.TOGGLE.getTranslatedKeyMessage().getString() + ")");

		var look = section("LOOK");
		segmented(look, "Style", ClockConfig.Style.values(), () -> c.style, v -> c.style = v,
			"Ring around a point, a charge bar, or just a number");
		segmented(look, "Position", ClockConfig.Position.values(), () -> c.position, v -> c.position = v,
			"Relative to the crosshair. Custom uses only the offsets below.");
		slider(look, "Offset X", -200, 200, 1, () -> c.offsetX, v -> c.offsetX = (int) v, " px", "From the chosen position");
		slider(look, "Offset Y", -150, 150, 1, () -> c.offsetY, v -> c.offsetY = (int) v, " px", null);
		slider(look, "Size", 8, 40, 1, () -> c.size, v -> c.size = (int) v, " px", "Ring radius or bar height scale");
		slider(look, "Opacity", 20, 100, 5, () -> Math.round(c.opacity * 100), v -> c.opacity = (float) (v / 100.0), " %", null);

		var info = section("INFO");
		toggle(info, "Percent", () -> c.showPercent, v -> c.showPercent = v, "Show charge as 0–100%");
		toggle(info, "Seconds left", () -> c.showSeconds, v -> c.showSeconds = v, "Time until the attack is fully charged");
		toggle(info, "Weapon stats", () -> c.showWeaponStats, v -> c.showWeaponStats = v,
			"Attack speed and damage at full charge (attribute damage, including Strength). Sharpness is not included.");
		toggle(info, "READY flash", () -> c.showReadyText, v -> c.showReadyText = v, "Flash READY when the cooldown finishes");
		toggle(info, "Crit-ready hint", () -> c.critHint, v -> c.critHint = v,
			"Show CRIT when you are falling and would land a critical hit");
		toggle(info, "Shield-disable hint", () -> c.shieldHint, v -> c.shieldHint = v,
			"Show DISABLES SHIELD when the held weapon can disable blocking (axes do this)");
		toggle(info, "Tick sound when ready", () -> c.readySound, v -> c.readySound = v, "A short pickup tick at full charge");
		toggle(info, "Hide vanilla indicator", () -> c.hideVanilla, v -> c.hideVanilla = v,
			"Hide Minecraft's own crosshair or hotbar attack indicator while this mod is on");

		var colors = section("COLORS");
		color(colors, "Charging", () -> c.chargeColor, v -> c.chargeColor = v & 0xFFFFFF, 0xFFD84A, "While the cooldown is filling");
		color(colors, "Ready", () -> c.readyColor, v -> c.readyColor = v & 0xFFFFFF, 0x60F070, "At 100% charge");
		color(colors, "Track", () -> c.trackColor, v -> c.trackColor = v & 0xFFFFFF, 0x2C2C3B, "The empty part of the ring or bar");
		color(colors, "Text", () -> c.textColor, v -> c.textColor = v & 0xFFFFFF, 0xE8E8F0, null);
		color(colors, "Crit hint", () -> c.critColor, v -> c.critColor = v & 0xFFFFFF, 0xFF8A3A, null);
		color(colors, "Shield hint", () -> c.shieldColor, v -> c.shieldColor = v & 0xFFFFFF, 0x4F8CFF, null);

		var keys = section("KEYS");
		keyInfo(keys, "Toggle this mod", ClockMod.TOGGLE);
		note(keys, "Open this menu from Mod Hub (F8) or Mod Menu.");
	}

	@Override
	protected void save() {
		ClockConfig.save();
	}

	@Override
	protected String footerLeft() {
		return ClockMod.TOGGLE.getTranslatedKeyMessage().getString() + " toggles   ·   Esc";
	}

	@Override
	protected String footerRight() {
		return ClockConfig.get().enabled ? "on" : "off";
	}
}
