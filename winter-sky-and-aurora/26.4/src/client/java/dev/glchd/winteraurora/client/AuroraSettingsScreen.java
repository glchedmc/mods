package dev.glchd.winteraurora.client;

import dev.glchd.winteraurora.client.ui.ThemedScreen;
import dev.glchd.winteraurora.core.AuroraConfig;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import org.jspecify.annotations.Nullable;

/** Dark clickable settings screen (also used by Mod Hub and Mod Menu, and opened by /aurora). */
public final class AuroraSettingsScreen extends ThemedScreen {
	public AuroraSettingsScreen(@Nullable Screen parent) {
		super("Winter Sky and Aurora", parent);
	}

	@Override
	protected String subtitle() {
		return "Settings";
	}

	@Override
	protected String footerRight() {
		return "config/winter_sky_and_aurora.json";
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
		AuroraConfigStore.save();
	}

	@Override
	protected boolean isOpenKey(KeyEvent event) {
		return WinterAuroraClient.OPEN != null && WinterAuroraClient.OPEN.matches(event);
	}

	@Override
	protected void build() {
		AuroraConfig c = AuroraConfigStore.get();
		master(() -> c.enabled, v -> c.enabled = v, "Turn the aurora and breath puffs on or off (also in Mod Hub, or /aurora toggle)");

		Section sky = section("Aurora");
		toggle(sky, "Northern lights", () -> c.aurora, v -> c.aurora = v, "Animated glowing aurora ribbons across the night sky (/aurora sky)");
		toggle(sky, "Always on (also during the day)", () -> c.alwaysOn, v -> c.alwaysOn = v, "Off: night only, fading in at dusk and out at dawn (/aurora always)");
		slider(sky, "Intensity", 0.1, 2.0, 0.05, () -> c.intensity, v -> c.intensity = Math.round(v * 20) / 20.0, "x", "Brightness of the ribbons");
		slider(sky, "Speed", 0.1, 3.0, 0.05, () -> c.speed, v -> c.speed = Math.round(v * 20) / 20.0, "x", "How fast the ribbons wave and shimmer");
		slider(sky, "Ribbons", 1, 6, 1, () -> c.ribbons, v -> c.ribbons = (int) Math.round(v), "", null);
		toggle(sky, "Fade out in rain and snow", () -> c.hideInRain, v -> c.hideInRain = v, null);
		toggle(sky, "Only in the Overworld", () -> c.overworldOnly, v -> c.overworldOnly = v, null);

		Section colors = section("Colors");
		segmented(colors, "Palette", AuroraConfig.PALETTES, () -> c.palette, v -> c.palette = v, "Emerald Frost, Holiday Red & Green, Arctic Violet, or your own 3 custom colors (/aurora palette <name>)");
		color(colors, "Custom primary (bottom)", () -> c.customPrimary, v -> c.customPrimary = v, 0x2BFF9A, "Used when Palette is Custom");
		color(colors, "Custom secondary (middle)", () -> c.customSecondary, v -> c.customSecondary = v, 0x35D6FF, "Used when Palette is Custom");
		color(colors, "Custom accent (tips)", () -> c.customAccent, v -> c.customAccent = v, 0xB26BFF, "Used when Palette is Custom");

		Section breath = section("Frosty Breath");
		toggle(breath, "Breath puffs", () -> c.breath, v -> c.breath = v, "Gentle frosty puffs in front of you every few seconds (/aurora breath)");
		slider(breath, "Puff frequency", 0.25, 3.0, 0.05, () -> c.breathAmount, v -> c.breathAmount = Math.round(v * 20) / 20.0, "x", null);
		toggle(breath, "Only in cold (snowy) biomes", () -> c.breathColdOnly, v -> c.breathColdOnly = v, null);

		Section about = section("About");
		note(about, "Everything is drawn only on your screen, so it works on any server and nobody else sees it.");
		note(about, "Commands: /aurora (opens this screen), /aurora toggle, /aurora palette <emerald|holiday|arctic|custom>, /aurora always, /aurora breath, /aurora sky");
		if (WinterAuroraClient.OPEN != null) {
			keyInfo(about, "Settings key", WinterAuroraClient.OPEN);
		}
	}
}
