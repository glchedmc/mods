package mc.glched.sightline;

import mc.glched.sightline.ui.ThemedScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import org.jspecify.annotations.Nullable;

/** Target Block Info settings in the Entity ESP style. */
public class SightLineScreen extends ThemedScreen {
	public SightLineScreen(@Nullable Screen parent) {
		super("Target Block Info", parent);
	}

	@Override
	protected String subtitle() {
		return "long-range block readout";
	}

	@Override
	protected int preferredWidth() {
		return 420;
	}

	@Override
	protected int preferredHeight() {
		return 270;
	}

	@Override
	protected void build() {
		SightLineConfig c = SightLineConfig.get();
		master(() -> c.hudEnabled, v -> c.hudEnabled = v, "HUD (" + SightLineClient.toggleKey.getTranslatedKeyMessage().getString() + ")");

		Section show = section("SHOW");
		toggle(show, "Distance", () -> c.showDistance, v -> c.showDistance = v, null);
		toggle(show, "Block name", () -> c.showBlock, v -> c.showBlock = v, null);
		toggle(show, "Coordinates", () -> c.showCoords, v -> c.showCoords = v, null);
		toggle(show, "\"Out of range\" line", () -> c.showOutOfRange, v -> c.showOutOfRange = v, "Shown when nothing is hit within range");
		segmented(show, "Decimals", new String[]{"0", "1", "2", "3"}, () -> c.decimals, i -> c.decimals = i, "Digits after the point in the distance");

		Section trace = section("TRACE");
		slider(trace, "Max range", 1, 64, 1, () -> c.maxRangeChunks, v -> c.maxRangeChunks = (int) v, " chunks",
			"Also limited by your render distance");
		toggle(trace, "Stop at water / lava", () -> c.hitFluids, v -> c.hitFluids = v, "Off: looks straight through liquids");

		Section look = section("LOOK");
		toggle(look, "Themed panel", () -> c.themedPanel, v -> c.themedPanel = v, "Off: the original plain text backdrop");
		segmented(look, "Position", SightLineConfig.Position.values(), () -> c.position, v -> c.position = v, null);
		slider(look, "Panel opacity", 20, 100, 5, () -> Math.round(c.panelOpacity * 100), v -> c.panelOpacity = (float) (v / 100.0), " %", null);
		color(look, "Accent color", () -> c.accentColor, v -> c.accentColor = v & 0xFFFFFF, 0x4F8CFF, "The bar on the left of the panel");

		Section keys = section("KEYS");
		keyInfo(keys, "Open this menu", SightLineClient.menuKey);
		keyInfo(keys, "Toggle HUD", SightLineClient.toggleKey);
	}

	@Override
	protected void save() {
		SightLineConfig.save();
	}

	@Override
	protected boolean isOpenKey(KeyEvent event) {
		return SightLineClient.menuKey.matches(event);
	}

	@Override
	protected boolean extraKey(KeyEvent event) {
		if (SightLineClient.toggleKey.matches(event)) {
			SightLineConfig.get().hudEnabled = !SightLineConfig.get().hudEnabled;
			save();
			return true;
		}
		return false;
	}

	@Override
	protected String footerLeft() {
		return SightLineClient.menuKey.getTranslatedKeyMessage().getString() + " close   ·   " + SightLineClient.toggleKey.getTranslatedKeyMessage().getString() + " toggle HUD   ·   Esc";
	}
}
