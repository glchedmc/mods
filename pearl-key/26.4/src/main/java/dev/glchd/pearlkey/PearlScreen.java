package dev.glchd.pearlkey;

import dev.glchd.pearlkey.ui.ThemedScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import org.jspecify.annotations.Nullable;

/** The dark config menu: throwing options, HUD and keys. */
public class PearlScreen extends ThemedScreen {
	public PearlScreen(@Nullable Screen parent) {
		super("Pearl Key", parent);
	}

	private static PearlConfig c() {
		return PearlConfig.get();
	}

	@Override
	protected String subtitle() {
		return "throw ender pearls with their own key";
	}

	@Override
	protected int preferredWidth() {
		return 500;
	}

	@Override
	protected int preferredHeight() {
		return 320;
	}

	@Override
	protected void save() {
		PearlConfig.save();
	}

	@Override
	protected void build() {
		master(() -> c().enabled, on -> c().enabled = on, "Master switch. Off = the pearl key does nothing and the HUD is hidden.");

		var t = section("THROWING");
		keyInfo(t, "Throw key", PearlKeyMod.THROW);
		toggle(t, "Use pearls from the inventory", () -> c().pullFromInventory, v -> c().pullFromInventory = v,
			"If there is no ender pearl in your hotbar, swap one in from the main inventory with a normal inventory click, throw it, and swap it back on the next tick.");
		segmented(t, "When held", new String[]{"One per press", "Repeat while held"}, () -> c().holdToRepeat ? 1 : 0, v -> c().holdToRepeat = v == 1,
			"One per press = each press throws one pearl. Repeat while held = keep throwing while the key is held, as fast as the pearl cooldown allows.");
		toggle(t, "Messages", () -> c().showMessages, v -> c().showMessages = v,
			"Show a small action bar message when you have no pearl or the pearl is on cooldown.");
		note(t, "The pearl is thrown with the same packets as a normal right click, and your hotbar goes back to what you were holding on the next tick.");

		var h = section("HUD");
		toggle(h, "Show pearl HUD", () -> c().showHud, v -> c().showHud = v, "Small indicator with your pearl count and cooldown.");
		toggle(h, "Show pearl icon", () -> c().hudShowIcon, v -> c().hudShowIcon = v, "Draw the ender pearl icon next to the count.");
		toggle(h, "Show cooldown", () -> c().hudShowCooldown, v -> c().hudShowCooldown = v, "While the pearl is on cooldown, colour the text and show a small bar.");
		toggle(h, "Hide when you have no pearls", () -> c().hudHideWhenEmpty, v -> c().hudHideWhenEmpty = v, "Hide the HUD when you carry no ender pearls.");
		toggle(h, "Background", () -> c().hudBackground, v -> c().hudBackground = v, "Dark rounded background behind the HUD.");
		slider(h, "Position X", 0, 100, 1, () -> c().hudX * 100, v -> c().hudX = v / 100, "%", "Horizontal position.");
		slider(h, "Position Y", 0, 100, 1, () -> c().hudY * 100, v -> c().hudY = v / 100, "%", "Vertical position.");
		slider(h, "Scale", 0.5, 3.0, 0.1, () -> c().hudScale, v -> c().hudScale = v, "x", "Size of the HUD.");
		color(h, "Text colour", () -> c().hudColor, v -> c().hudColor = v, 0xFFE8E8F0, "Colour of the pearl count.");
		color(h, "Cooldown colour", () -> c().hudCooldownColor, v -> c().hudCooldownColor = v, 0xFFFFD24A, "Colour while the pearl is on cooldown.");
		buttons(h, new String[]{"Move HUD by dragging", "Reset HUD position"},
			new Runnable[]{() -> Minecraft.getInstance().gui.setScreen(new PearlHudEditScreen(this)), () -> {
				c().hudX = 0.5;
				c().hudY = 0.86;
				c().hudScale = 1.0;
				save();
			}}, new String[]{"Open a screen where you can drag the HUD where you want it.", "Put the HUD back above the hotbar."});
	}
}
