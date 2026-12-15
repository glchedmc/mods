package dev.glchd.steedscope;

import dev.glchd.steedscope.ui.ThemedScreen;
import net.minecraft.client.gui.screens.Screen;
import org.jspecify.annotations.Nullable;

public class SteedScopeScreen extends ThemedScreen {
	public SteedScopeScreen(@Nullable Screen parent) {
		super("Horse Stats", parent);
	}

	@Override
	protected String subtitle() {
		return "speed, jump, health and taming of the mount you look at or ride";
	}

	@Override
	protected int preferredHeight() {
		return 368;
	}

	@Override
	protected void build() {
		SteedScopeConfig c = SteedScopeConfig.get();
		master(() -> c.enabled, v -> c.enabled = v, "Turns the HUD and floating labels off completely");

		var panel = section("HUD");
		toggle(panel, "Show panel", () -> c.showHud, v -> c.showHud = v, "The dark card with speed, jump, health and owner");
		toggle(panel, "Show while riding", () -> c.showWhileRiding, v -> c.showWhileRiding = v, "Show the mount you are sitting on");
		toggle(panel, "Show when looking", () -> c.showWhenLooking, v -> c.showWhenLooking = v, "Show a mount under the crosshair, up to 10 blocks away");
		segmented(panel, "Position", SteedScopeConfig.Corner.values(), () -> c.corner, v -> c.corner = v, "Corner of the screen for the panel");
		slider(panel, "Scale", 50, 200, 5, () -> Math.round(c.scale * 100), v -> c.scale = (float) (v / 100.0), " %", "Size of the panel");
		color(panel, "Accent", () -> c.accentColor, v -> c.accentColor = v & 0xFFFFFF, 0xE8C05C, "Bar on the left of the panel and labels");

		var extra = section("DETAILS");
		segmented(extra, "Units", new String[] {"Blocks/sec", "Attribute"}, () -> c.unitsBlocksPerSec ? 0 : 1, v -> c.unitsBlocksPerSec = v == 0,
			"Blocks/sec is the vanilla horse conversion (speed × 42.16). Attribute shows the raw movement_speed and jump_strength values.");
		toggle(extra, "Floating labels", () -> c.floatingLabels, v -> c.floatingLabels = v, "Small speed and jump tags above nearby mounts. Off by default.");

		var keys = section("KEYS");
		keyInfo(keys, "Open this menu", SteedScopeMod.OPEN_MENU);
		note(keys, "You can also open this menu from Mod Hub (F8) or Mod Menu.");
	}

	@Override
	protected void save() {
		SteedScopeConfig.save();
	}

	@Override
	protected String footerLeft() {
		return SteedScopeMod.OPEN_MENU.getTranslatedKeyMessage().getString() + " menu   ·   Esc";
	}

	@Override
	protected String footerRight() {
		return SteedScopeConfig.get().enabled ? "on" : "off";
	}
}
