package dev.glchd.holidaygifts.client;

import dev.glchd.holidaygifts.client.ui.ThemedScreen;
import dev.glchd.holidaygifts.core.GiftConfig;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import org.jspecify.annotations.Nullable;

/** Dark clickable settings screen (also used by Mod Hub and Mod Menu, and opened by /holidaygifts). */
public final class GiftSettingsScreen extends ThemedScreen {
	public GiftSettingsScreen(@Nullable Screen parent) {
		super("Holiday Gift Boxes", parent);
	}

	@Override
	protected String subtitle() {
		return "Settings";
	}

	@Override
	protected String footerRight() {
		return "config/holiday_gift_boxes.json";
	}

	@Override
	protected int preferredWidth() {
		return 520;
	}

	@Override
	protected int preferredHeight() {
		return 330;
	}

	@Override
	protected void save() {
		GiftConfigStore.save();
	}

	@Override
	protected boolean isOpenKey(KeyEvent event) {
		return GiftClient.OPEN != null && GiftClient.OPEN.matches(event);
	}

	@Override
	protected void build() {
		GiftConfig c = GiftConfigStore.get();
		master(() -> c.enabled, v -> c.enabled = v, "Wrap containers as gifts on or off (also in Mod Hub, or /holidaygifts toggle)");

		Section look = section("Gift Look");
		segmented(look, "Colors", GiftConfig.PRESETS, () -> c.preset, v -> c.preset = v, "Classic Red/Gold, Pine Green/Silver, Icy Blue/White, or Rainbow (each container gets its own fixed color) (/holidaygifts preset <name>)");
		slider(look, "Ribbon width", 0.05, 0.30, 0.01, () -> c.ribbonWidth, v -> c.ribbonWidth = Math.round(v * 100) / 100.0, "blocks", null);
		slider(look, "Opacity", 0.15, 1.0, 0.05, () -> c.opacity, v -> c.opacity = Math.round(v * 20) / 20.0, "", "Lower values make the ribbons see-through");
		slider(look, "Glow", 0.0, 1.0, 0.05, () -> c.glow, v -> c.glow = Math.round(v * 20) / 20.0, "", "Soft colored halo around the ribbons and bow");
		toggle(look, "Top bow", () -> c.bow, v -> c.bow = v, "Draw the bow on top of the gift");
		slider(look, "Distance", 8, 64, 1, () -> c.radius, v -> c.radius = (int) Math.round(v), "blocks", "How far away containers still get wrapped");

		Section which = section("Containers");
		toggle(which, "Chests", () -> c.chests, v -> c.chests = v, "Double chests are wrapped as one big gift");
		toggle(which, "Trapped chests", () -> c.trappedChests, v -> c.trappedChests = v, null);
		toggle(which, "Ender chests", () -> c.enderChests, v -> c.enderChests = v, null);
		toggle(which, "Barrels", () -> c.barrels, v -> c.barrels = v, null);
		toggle(which, "Shulker boxes", () -> c.shulkerBoxes, v -> c.shulkerBoxes = v, null);

		Section sp = section("Sparkles");
		toggle(sp, "Sparkle when a container opens", () -> c.sparkles, v -> c.sparkles = v, "A small burst of sparkles above a container as it starts to open (/holidaygifts sparkles)");
		slider(sp, "Sparkle amount", 4, 60, 1, () -> c.sparkleAmount, v -> c.sparkleAmount = (int) Math.round(v), "", null);

		Section about = section("About");
		note(about, "Gifts are drawn only on your screen, so it works on any server and nobody else sees them.");
		note(about, "Commands: /holidaygifts (opens this screen), /holidaygifts toggle, /holidaygifts sparkles, /holidaygifts preset <classic|pine|icy|rainbow>");
		if (GiftClient.OPEN != null) {
			keyInfo(about, "Settings key", GiftClient.OPEN);
		}
	}
}
