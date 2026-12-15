package dev.glchd.swifthand;

import dev.glchd.swifthand.ui.ThemedScreen;
import net.minecraft.client.gui.screens.Screen;
import org.jspecify.annotations.Nullable;

public class SwiftHandScreen extends ThemedScreen {
	public SwiftHandScreen(@Nullable Screen parent) {
		super("Fast Place", parent);
	}

	@Override
	protected String subtitle() {
		return "faster right-click placing while you hold the use key";
	}

	@Override
	protected int preferredHeight() {
		return 320;
	}

	@Override
	protected void build() {
		SwiftHandConfig c = SwiftHandConfig.get();
		master(() -> c.enabled, v -> c.enabled = v, "Master switch (" + SwiftHandMod.TOGGLE.getTranslatedKeyMessage().getString() + ")");

		var use = section("USE");
		slider(use, "Delay", 0, 4, 1, () -> c.delayTicks, v -> c.delayTicks = (int) v, " ticks",
			"Ticks to wait after each use. 0 is as fast as vanilla will go while you hold the button. 4 is vanilla speed.");
		toggle(use, "Blocks only", () -> c.blocksOnly, v -> c.blocksOnly = v,
			"Only shorten the delay when you are holding a placeable block. Food, bows, buckets and other items stay at vanilla speed.");
		note(use, "This is not an auto clicker. It only removes the vanilla cooldown while you are holding the use key. Some server anti-cheats may flag very fast placing.");

		var hud = section("HUD");
		toggle(hud, "Show indicator", () -> c.showHud, v -> c.showHud = v, "A small “Fast Place” label while the mod is on");
		color(hud, "Color", () -> c.hudColor, v -> c.hudColor = v & 0xFFFFFF, 0xF4C14D, "Accent on the HUD card");
		slider(hud, "Opacity", 20, 100, 5, () -> Math.round(c.hudOpacity * 100), v -> c.hudOpacity = (float) (v / 100.0), " %", null);
		slider(hud, "Position X", 0, 800, 2, () -> c.hudX, v -> c.hudX = (int) v, " px", null);
		slider(hud, "Position Y", 0, 450, 2, () -> c.hudY, v -> c.hudY = (int) v, " px", null);

		var keys = section("KEYS");
		keyInfo(keys, "Toggle this mod", SwiftHandMod.TOGGLE);
		keyInfo(keys, "Open this menu", SwiftHandMod.OPEN_MENU);
		note(keys, "You can also open this menu from Mod Hub (F8) or Mod Menu.");
	}

	@Override
	protected void save() {
		SwiftHandConfig.save();
	}

	@Override
	protected String footerLeft() {
		return SwiftHandMod.TOGGLE.getTranslatedKeyMessage().getString() + " toggles   ·   " + SwiftHandMod.OPEN_MENU.getTranslatedKeyMessage().getString() + " menu   ·   Esc";
	}

	@Override
	protected String footerRight() {
		return SwiftHandConfig.get().enabled ? "on" : "off";
	}
}
