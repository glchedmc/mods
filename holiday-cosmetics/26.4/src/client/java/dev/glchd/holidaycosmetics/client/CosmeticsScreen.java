package dev.glchd.holidaycosmetics.client;

import dev.glchd.holidaycosmetics.client.ui.ThemedScreen;
import dev.glchd.holidaycosmetics.core.CosmeticMath;
import dev.glchd.holidaycosmetics.core.CosmeticsConfig;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import org.jspecify.annotations.Nullable;

/** Dark clickable wardrobe and settings screen (Mod Hub, Mod Menu, keybind, /cosmetics). */
public final class CosmeticsScreen extends ThemedScreen {
	public CosmeticsScreen(@Nullable Screen parent) {
		super("Holiday Cosmetics", parent);
	}

	@Override
	protected String subtitle() {
		return "Wardrobe & Settings";
	}

	@Override
	protected String footerRight() {
		return "config/holiday_cosmetics.json";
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
		CosmeticsStore.save();
	}

	@Override
	protected boolean isOpenKey(KeyEvent event) {
		return HolidayCosmeticsClient.OPEN != null && HolidayCosmeticsClient.OPEN.matches(event);
	}

	@Override
	protected void build() {
		CosmeticsConfig c = CosmeticsStore.get();
		master(() -> c.enabled, v -> c.enabled = v, "Turn all holiday cosmetics on or off (also in Mod Hub, or /cosmetics toggle)");

		Section presets = section("Presets");
		Runnable[] acts = new Runnable[CosmeticMath.PRESETS.length];
		for (int i = 0; i < acts.length; i++) {
			final String p = CosmeticMath.PRESETS[i];
			acts[i] = () -> c.applyPreset(p);
		}
		buttons(presets, CosmeticMath.PRESET_LABELS, acts, new String[]{
			"Santa Hat + Christmas Sweater + Festive Scarf",
			"Reindeer Antlers (Rudolph nose) + Christmas Sweater + Festive Scarf",
			"Frost Halo + Candy Cane Wings + Snowflake Trail",
			"Wear every cosmetic",
			"Take everything off"});
		info(presets, "Wearing", () -> c.enabled ? CosmeticMath.describe(c.mask()) + " (" + c.activeCount() + "/" + CosmeticMath.COUNT + ")" : "Off");

		Section w = section("Wardrobe");
		toggle(w, "Christmas Sweater", () -> c.christmasSweater, v -> c.christmasSweater = v, "Full-overlay 3D festive knit sweater with sleeves and a pixel-art Christmas tree");
		toggle(w, "Santa Hat", () -> c.santaHat, v -> c.santaHat = v, "Classic red cone seated flush on the head with white fur trim and pom-pom");
		toggle(w, "Reindeer Antlers", () -> c.antlers, v -> c.antlers = v, "Chunky 3D sculpted Minecraft-style antlers attached to the head");
		toggle(w, "Rudolph Nose", () -> c.rudolphNose, v -> c.rudolphNose = v, "Glowing red nose, shown with the antlers");
		toggle(w, "Frost Halo", () -> c.frostHalo, v -> c.frostHalo = v, "Gently rotating, bobbing icy ring floating above the head");
		toggle(w, "Candy Cane Wings", () -> c.candyWings, v -> c.candyWings = v, "Striped wings on the back that flap when you move or jump");
		toggle(w, "Festive Scarf", () -> c.scarf, v -> c.scarf = v, "Striped neck scarf with two trailing ends");
		toggle(w, "Snowflake Trail", () -> c.snowTrail, v -> c.snowTrail = v, "Snowflakes and sparkles trail behind you as you walk, sprint or fly (/cosmetics trail)");
		slider(w, "Trail density", 0.25, 3.0, 0.25, () -> c.trailDensity, v -> c.trailDensity = Math.round(v * 4) / 4.0, "x", null);

		Section who = section("Visibility");
		toggle(who, "Show on self (third person)", () -> c.showOnSelf, v -> c.showOnSelf = v, "Your own cosmetics; hidden in first person so they never block your view");
		toggle(who, "Show on other players", () -> c.showOnOthers, v -> c.showOnOthers = v, "Dress other players in your wardrobe too (only on your screen)");

		Section fit = section("Fit & Animation");
		slider(fit, "Scale", 0.5, 2.0, 0.05, () -> c.scale, v -> c.scale = Math.round(v * 20) / 20.0, "x", null);
		slider(fit, "Height offset", -0.5, 0.5, 0.025, () -> c.heightOffset, v -> c.heightOffset = Math.round(v * 40) / 40.0, "blocks", null);
		slider(fit, "Animation speed", 0.25, 3.0, 0.05, () -> c.animationSpeed, v -> c.animationSpeed = Math.round(v * 20) / 20.0, "x", "Halo rotation, wing flap and scarf sway speed");

		Section col = section("Colors");
		color(col, "Sweater base", () -> c.sweaterPrimary, v -> c.sweaterPrimary = v, 0xC81E2B, null);
		color(col, "Sweater tree & bands", () -> c.sweaterAccent, v -> c.sweaterAccent = v, 0x1E8A3E, null);
		color(col, "Sweater collar & cuffs", () -> c.sweaterTrim, v -> c.sweaterTrim = v, 0xF5F2E8, null);
		color(col, "Santa Hat", () -> c.hatPrimary, v -> c.hatPrimary = v, 0xD92632, null);
		color(col, "Santa Hat trim & pom-pom", () -> c.hatTrim, v -> c.hatTrim = v, 0xF6F6FA, null);
		color(col, "Antlers", () -> c.antlerColor, v -> c.antlerColor = v, 0x8B5A2B, null);
		color(col, "Rudolph nose", () -> c.noseColor, v -> c.noseColor = v, 0xFF2A2A, null);
		color(col, "Frost Halo", () -> c.haloPrimary, v -> c.haloPrimary = v, 0x8FD8FF, null);
		color(col, "Frost Halo sparkle", () -> c.haloAccent, v -> c.haloAccent = v, 0xFFD76A, null);
		color(col, "Candy Cane Wings", () -> c.wingPrimary, v -> c.wingPrimary = v, 0xE0263A, null);
		color(col, "Candy Cane Wings stripes", () -> c.wingAccent, v -> c.wingAccent = v, 0xFFFFFF, null);
		color(col, "Festive Scarf", () -> c.scarfPrimary, v -> c.scarfPrimary = v, 0xD92632, null);
		color(col, "Festive Scarf stripes", () -> c.scarfAccent, v -> c.scarfAccent = v, 0x2FBF5A, null);

		Section about = section("About");
		note(about, "Everything is drawn only on your screen, so it works on any server and nobody else sees it.");
		note(about, "Commands: /cosmetics or /holidaycosmetics (opens this screen), /cosmetics toggle, /cosmetics preset <santa|reindeer|angel|all|off>, /cosmetics trail");
		if (HolidayCosmeticsClient.OPEN != null) {
			keyInfo(about, "Wardrobe key", HolidayCosmeticsClient.OPEN);
		}
	}
}
