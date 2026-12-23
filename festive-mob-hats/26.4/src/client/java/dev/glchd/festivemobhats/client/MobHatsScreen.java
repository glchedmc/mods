package dev.glchd.festivemobhats.client;

import dev.glchd.festivemobhats.client.ui.ThemedScreen;
import dev.glchd.festivemobhats.core.MobHatsConfig;
import dev.glchd.festivemobhats.core.MobHatsConfig.HatStyle;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import org.jspecify.annotations.Nullable;

/** Dark clickable settings screen (Mod Hub, Mod Menu, keybind, /mobhats). */
public final class MobHatsScreen extends ThemedScreen {
	public MobHatsScreen(@Nullable Screen parent) {
		super("Festive Mob Hats", parent);
	}

	@Override
	protected String subtitle() {
		return "Settings";
	}

	@Override
	protected String footerRight() {
		return "config/festivemobhats.json";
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
		MobHatsStore.save();
	}

	@Override
	protected boolean isOpenKey(KeyEvent event) {
		return FestiveMobHatsClient.OPEN != null && FestiveMobHatsClient.OPEN.matches(event);
	}

	@Override
	protected void build() {
		MobHatsConfig c = MobHatsStore.get();
		master(() -> c.enabled, v -> c.enabled = v, "Turn festive mob hats on or off (also in Mod Hub, or /mobhats toggle)");

		Section st = section("Hat Style");
		segmented(st, "Style", new String[]{"Mixed", "Santa Hat", "Elf Hat", "Antlers"},
			() -> c.hatStyle.ordinal(), i -> c.hatStyle = HatStyle.values()[i],
			"Mixed gives each mob its own fixed hat (Santa, Elf or Reindeer Antlers)");
		toggle(st, "Red nose with antlers", () -> c.redNose, v -> c.redNose = v, "Glowing red Rudolph nose on friendly mobs wearing antlers");

		Section who = section("Who Wears Hats");
		toggle(who, "Villagers & Wandering Traders", () -> c.villagers, v -> c.villagers = v, null);
		toggle(who, "Golems", () -> c.golems, v -> c.golems = v, "Iron, snow and copper golems");
		toggle(who, "Passive mobs", () -> c.passiveMobs, v -> c.passiveMobs = v, "Pigs, cows, sheep, wolves, cats, horses, foxes and other animals");
		toggle(who, "Hostile mobs", () -> c.hostileMobs, v -> c.hostileMobs = v, "Zombies, skeletons, creepers, piglins, pillagers, endermen and others");
		toggle(who, "Other players", () -> c.otherPlayers, v -> c.otherPlayers = v, "Off by default so it doesn't double up with Holiday Cosmetics");

		Section look = section("Distance & Size");
		slider(look, "Render distance", 8, 64, 1, () -> c.renderDistance, v -> c.renderDistance = Math.round(v), "blocks", "Mobs farther away than this don't get hats");
		slider(look, "Hat scale", 0.5, 2.0, 0.05, () -> c.hatScale, v -> c.hatScale = Math.round(v * 20) / 20.0, "x", null);

		Section col = section("Colors");
		color(col, "Santa hat", () -> c.santaColor, v -> c.santaColor = v, 0xD92632, null);
		color(col, "Elf hat", () -> c.elfColor, v -> c.elfColor = v, 0x2E9E4F, null);
		color(col, "Trim & pom-pom", () -> c.trimColor, v -> c.trimColor = v, 0xF6F6FA, "Santa hat brim and pom-pom");
		color(col, "Elf band & jingle pom", () -> c.elfTrimColor, v -> c.elfTrimColor = v, 0xE8B93A, null);
		color(col, "Antlers", () -> c.antlerColor, v -> c.antlerColor = v, 0x8B5A2B, null);
		color(col, "Red nose", () -> c.noseColor, v -> c.noseColor = v, 0xFF2A2A, null);

		Section about = section("About");
		note(about, "Hats are drawn only on your screen, so this works on any server and nobody else sees them.");
		note(about, "Commands: /mobhats (opens this screen), /mobhats toggle, /mobhats style <mixed|santa|elf|antlers>");
		if (FestiveMobHatsClient.OPEN != null) {
			keyInfo(about, "Settings key", FestiveMobHatsClient.OPEN);
		}
	}
}
