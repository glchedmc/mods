package dev.glchd.santasleigh.client;

import dev.glchd.santasleigh.client.ui.ThemedScreen;
import dev.glchd.santasleigh.core.SleighConfig;
import dev.glchd.santasleigh.core.SleighMath;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import org.jspecify.annotations.Nullable;

/** Dark clickable settings screen (Mod Hub, Mod Menu, keybind, /santasleigh). */
public final class SleighScreen extends ThemedScreen {
	public SleighScreen(@Nullable Screen parent) {
		super("Santa Sleigh Sky", parent);
	}

	@Override
	protected String subtitle() {
		return "Settings";
	}

	@Override
	protected String footerRight() {
		return "config/santasleigh.json";
	}

	@Override
	protected int preferredWidth() {
		return 500;
	}

	@Override
	protected int preferredHeight() {
		return 330;
	}

	@Override
	protected void save() {
		SleighStore.save();
	}

	@Override
	protected boolean isOpenKey(KeyEvent event) {
		return SantaSleighClient.OPEN != null && SantaSleighClient.OPEN.matches(event);
	}

	@Override
	protected void build() {
		SleighConfig c = SleighStore.get();
		master(() -> c.enabled, v -> c.enabled = v, "Turn Santa's flybys on or off (also in Mod Hub, or /santasleigh toggle)");

		Section fly = section("Flybys");
		buttons(fly, new String[]{"Fly Now!"}, new Runnable[]{() -> SleighCommands.say(SleighRenderer.flyNow(Minecraft.getInstance()))},
			new String[]{"Send Santa and his reindeer across the sky right now (works in daytime too, or /santasleigh fly)"});
		toggle(fly, "Night only", () -> c.nightOnly, v -> c.nightOnly = v, "Automatic flybys only happen at night; Fly Now! and /santasleigh fly always work");
		slider(fly, "Flyby frequency", 0.5, 60.0, 0.5, () -> c.frequencyMinutes, v -> c.frequencyMinutes = Math.round(v * 2) / 2.0, "min", "Minutes between automatic flybys");
		slider(fly, "Speed", 0.25, 3.0, 0.05, () -> c.speed, v -> c.speed = Math.round(v * 20) / 20.0, "x", "How fast the sleigh crosses the sky");
		info(fly, "Status", () -> {
			if (!c.enabled) {
				return "Off";
			}
			if (SleighRenderer.CONTROLLER.active()) {
				return "Santa is flying!";
			}
			long w = SleighRenderer.CONTROLLER.waitTicks();
			return SleighRenderer.CONTROLLER.scheduled() ? "Next flyby in about " + Math.round(SleighMath.secondsUntil(w)) + " s" : "Waiting";
		});

		Section look = section("Look");
		slider(look, "Height offset", -20.0, 60.0, 1.0, () -> c.heightOffset, v -> c.heightOffset = Math.round(v), "blocks", "Raises or lowers the sleigh from its default height of 32 blocks above you");
		slider(look, "Scale", 0.5, 3.0, 0.05, () -> c.scale, v -> c.scale = Math.round(v * 20) / 20.0, "x", null);
		slider(look, "Trail density", 0.0, 3.0, 0.25, () -> c.trailDensity, v -> c.trailDensity = Math.round(v * 4) / 4.0, "x", "Sparkling golden and snowy trail behind the sleigh (0 = off)");
		toggle(look, "Jingle bell sound", () -> c.jingleSound, v -> c.jingleSound = v, "Soft sleigh bells when Santa passes overhead");

		Section col = section("Colors");
		color(col, "Sleigh primary", () -> c.sleighColor, v -> c.sleighColor = v, 0xC8102E, "Sleigh body, Santa's suit and reindeer collars");
		color(col, "Trim", () -> c.trimColor, v -> c.trimColor = v, 0xF2C230, "Runners, trim, bells and buckles");
		color(col, "Trail sparkle", () -> c.trailColor, v -> c.trailColor = v, 0xFFD86B, null);

		Section about = section("About");
		note(about, "Santa, his sleigh and four reindeer (Rudolph in front with his glowing red nose) are drawn only on your screen, so it works on any server.");
		note(about, "Commands: /santasleigh (opens this screen), /santasleigh fly, /santasleigh toggle");
		if (SantaSleighClient.OPEN != null) {
			keyInfo(about, "Settings key", SantaSleighClient.OPEN);
		}
		if (SantaSleighClient.FLY != null) {
			keyInfo(about, "Fly Now key", SantaSleighClient.FLY);
		}
	}
}
