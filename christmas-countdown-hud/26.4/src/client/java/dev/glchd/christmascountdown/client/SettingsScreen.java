package dev.glchd.christmascountdown.client;

import dev.glchd.christmascountdown.client.ui.ThemedScreen;
import dev.glchd.christmascountdown.core.CountdownConfig;
import dev.glchd.christmascountdown.core.CountdownMath;
import dev.glchd.christmascountdown.core.CountdownMath.State;
import java.time.LocalDateTime;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import org.jspecify.annotations.Nullable;

/** Dark clickable settings screen (also opened by Mod Hub and Mod Menu). */
public final class SettingsScreen extends ThemedScreen {
	public SettingsScreen(@Nullable Screen parent) {
		super("Christmas Countdown HUD", parent);
	}

	private static CountdownConfig c() {
		return ChristmasCountdownClient.config();
	}

	@Override
	protected String subtitle() {
		return "countdown to Christmas and New Year";
	}

	@Override
	protected String footerRight() {
		return "config/christmascountdown.json";
	}

	@Override
	protected int preferredWidth() {
		return 480;
	}

	@Override
	protected int preferredHeight() {
		return 330;
	}

	@Override
	protected void save() {
		ChristmasCountdownClient.saveConfig();
	}

	@Override
	protected boolean isOpenKey(KeyEvent event) {
		return ChristmasCountdownClient.SETTINGS != null && ChristmasCountdownClient.SETTINGS.matches(event);
	}

	@Override
	protected void build() {
		master(() -> c().enabled, v -> c().enabled = v, "Turn the whole mod on or off (also in Mod Hub, F8).");

		Section now = section("Right now");
		info(now, "Showing", () -> {
			State s = CountdownMath.compute(LocalDateTime.now(), c().targetMode());
			return s.celebration() ? s.celebrationText() : CountdownMath.shortLabel(s) + " in " + CountdownMath.format(s.secondsLeft(), true, false);
		});
		segmented(now, "Target", CountdownConfig.TARGETS, () -> c().target, i -> c().target = i,
			"Auto: Christmas countdown, Merry Christmas! on Dec 25, New Year countdown Dec 26-31, Happy New Year! on Jan 1.");

		Section hud = section("Countdown HUD");
		toggle(hud, "Show countdown HUD", () -> c().hudEnabled, v -> c().hudEnabled = v, "Also toggled by /xmascountdown toggle.");
		segmented(hud, "Corner", CountdownConfig.CORNERS, () -> c().corner, i -> c().corner = i, "Where the countdown card sits on screen.");
		slider(hud, "X offset", 0, 200, 1, () -> c().offsetX, v -> c().offsetX = (int) Math.round(v), "px", "Distance from the left or right edge.");
		slider(hud, "Y offset", 0, 200, 1, () -> c().offsetY, v -> c().offsetY = (int) Math.round(v), "px", "Distance from the top or bottom edge.");
		slider(hud, "Scale", 0.5, 3.0, 0.05, () -> c().scale, v -> c().scale = Math.round(v * 100) / 100.0, "x", null);
		slider(hud, "Background opacity", 0, 100, 1, () -> Math.round(c().bgOpacity * 100), v -> c().bgOpacity = Math.round(v) / 100.0, "%", null);
		toggle(hud, "Show seconds", () -> c().showSeconds, v -> c().showSeconds = v, "Off: show days, hours and minutes only.");
		toggle(hud, "Compact mode", () -> c().compact, v -> c().compact = v, "One short line, e.g. \"Xmas: 2d 3h 4m\".");

		Section look = section("Colors");
		color(look, "Accent color", () -> c().accentColor, v -> c().accentColor = v, CountdownConfig.DEF_ACCENT, "Color of the title and the accent bar.");
		color(look, "Text color", () -> c().textColor, v -> c().textColor = v, CountdownConfig.DEF_TEXT, "Color of the countdown numbers.");
		color(look, "Background tint", () -> c().bgColor, v -> c().bgColor = v, CountdownConfig.DEF_BG, "Tint of the card background.");

		Section burst = section("Daily Login Burst");
		toggle(burst, "Daily login burst", () -> c().dailyBurst, v -> c().dailyBurst = v,
			"Once per day, when you join a world or server: confetti and snowflakes around the card plus a holiday greeting.");
		toggle(burst, "Bell chime", () -> c().chime, v -> c().chime = v, "Soft bell chime with the celebration.");
		info(burst, "Last celebrated", () -> c().lastBurstDate.isEmpty() ? "never" : c().lastBurstDate);
		buttons(burst, new String[] {"Test Celebration"}, new Runnable[] {ChristmasCountdownClient::testCelebration},
			new String[] {"Close settings and play the burst, greeting and chime now."});
		note(burst, "Commands: /xmascountdown opens this screen, /xmascountdown burst plays the celebration, /xmascountdown toggle shows or hides the HUD.");
		keyInfo(burst, "Open settings", ChristmasCountdownClient.SETTINGS);
	}
}
