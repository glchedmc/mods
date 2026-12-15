package dev.glchd.breedtimer;

import dev.glchd.breedtimer.ui.ThemedScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import org.jspecify.annotations.Nullable;

public class BreedScreen extends ThemedScreen {
	public BreedScreen(@Nullable Screen parent) {
		super("Breed Cooldown Timer", parent);
	}

	@Override
	protected String subtitle() {
		return "growth and breeding-cooldown labels over animals";
	}

	@Override
	protected int preferredHeight() {
		return 430;
	}

	@Override
	protected void build() {
		BreedConfig c = BreedConfig.get();
		master(() -> c.enabled, v -> c.enabled = v, "Master switch (" + BreedMod.TOGGLE.getTranslatedKeyMessage().getString() + ")");

		var show = section("DISPLAY");
		segmented(show, "Show labels", new String[] {"Nearby", "Looking at"},
			() -> c.mode == BreedConfig.Mode.LOOKING ? 1 : 0,
			v -> c.mode = v == 1 ? BreedConfig.Mode.LOOKING : BreedConfig.Mode.NEARBY,
			"Nearby draws a label on every tracked animal in range. Looking at only labels the animal under your crosshair.");
		toggle(show, "Show unknown", () -> c.showUnknown, v -> c.showUnknown = v,
			"Label animals whose exact age or cooldown the client has not seen yet");
		toggle(show, "Show Ready", () -> c.showReady, v -> c.showReady = v,
			"Show Ready after a tracked cooldown finishes or a baby you were timing grows up");
		toggle(show, "Show In love", () -> c.showInLove, v -> c.showInLove = v,
			"Hearts were just seen on this adult, before a baby appears");
		slider(show, "Range", 4, 64, 1, () -> c.radius, v -> c.radius = (int) v, " blocks",
			"How far away labels are drawn");
		slider(show, "Text size", 0.5, 4, 0.1, () -> c.labelScale, v -> c.labelScale = (float) v, "x",
			"How large the labels over animals are. Default is 1.5× the original size.");
		toggle(show, "Background", () -> c.showBackground, v -> c.showBackground = v,
			"A dark rounded card behind each label");
		toggle(show, "Outline", () -> c.showOutline, v -> c.showOutline = v,
			"A thin border around each label");
		slider(show, "Label opacity", 20, 100, 5, () -> Math.round(c.labelOpacity * 100), v -> c.labelOpacity = (float) (v / 100.0), " %",
			"Opacity of the label background and outline");

		var colors = section("COLORS");
		color(colors, "Ready", () -> c.readyColor, v -> c.readyColor = v & 0xFFFFFF, 0x60F070, "Adults that can breed now");
		color(colors, "On cooldown", () -> c.cooldownColor, v -> c.cooldownColor = v & 0xFFFFFF, 0xFFD84A, "Adults waiting out the 5-minute breed cooldown");
		color(colors, "Growing", () -> c.babyColor, v -> c.babyColor = v & 0xFFFFFF, 0x5AC8FA, "Babies still growing up");
		color(colors, "In love", () -> c.loveColor, v -> c.loveColor = v & 0xFFFFFF, 0xFF7AB8, null);
		color(colors, "Unknown", () -> c.unknownColor, v -> c.unknownColor = v & 0xFFFFFF, 0x8A8A8A, null);
		color(colors, "Growth locked", () -> c.lockedColor, v -> c.lockedColor = v & 0xFFFFFF, 0xC9A0FF, null);

		var keys = section("KEYS");
		keyInfo(keys, "Toggle this mod", BreedMod.TOGGLE);
		keyInfo(keys, "Open this menu", BreedMod.OPEN_MENU);
		note(keys, "You can also open this menu from Mod Hub (F8) or Mod Menu. The client does not receive exact ages. Timers start when love hearts and a nearby baby spawn are seen. Adults cool down for 5 minutes; babies grow for 20 minutes (40 for sniffers). Uncertain labels say unknown, or end with ~ if estimated.");
	}

	@Override
	protected void save() {
		BreedConfig.save();
	}

	@Override
	protected boolean isOpenKey(KeyEvent event) {
		return BreedMod.OPEN_MENU.matches(event);
	}

	@Override
	protected String footerLeft() {
		return BreedMod.TOGGLE.getTranslatedKeyMessage().getString() + " toggles   ·   " + BreedMod.OPEN_MENU.getTranslatedKeyMessage().getString() + " menu   ·   Esc";
	}

	@Override
	protected String footerRight() {
		return BreedConfig.get().enabled ? "on" : "off";
	}
}
