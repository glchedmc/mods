package dev.glchd.xppulse;

import dev.glchd.xppulse.ui.ThemedScreen;
import net.minecraft.client.gui.screens.Screen;
import org.jspecify.annotations.Nullable;

public class XpPulseScreen extends ThemedScreen {
	public XpPulseScreen(@Nullable Screen parent) {
		super("XP Rate Tracker", parent);
	}

	@Override
	protected String subtitle() {
		return "XP rate, session total and time to your next level";
	}

	@Override
	protected void build() {
		XpPulseConfig c = XpPulseConfig.get();
		master(() -> c.enabled, v -> c.enabled = v, "Master switch (" + XpPulseMod.TOGGLE.getTranslatedKeyMessage().getString() + ")");

		var hud = section("HUD");
		toggle(hud, "Only while gaining", () -> c.showOnlyWhileGaining, v -> c.showOnlyWhileGaining = v,
			"Hide the panel when you have not gained XP recently");
		toggle(hud, "Rate", () -> c.showRate, v -> c.showRate = v, "XP per minute and per hour over the rolling window");
		toggle(hud, "Session total", () -> c.showSession, v -> c.showSession = v, "XP collected since the last reset");
		toggle(hud, "Level progress", () -> c.showProgress, v -> c.showProgress = v, "Points into the current level");
		toggle(hud, "Time estimates", () -> c.showEta, v -> c.showEta = v, "Time until the next level and the target level");
		slider(hud, "Window length", 15, 600, 15, () -> c.windowSeconds, v -> c.windowSeconds = (int) v, " s",
			"How far back the rate looks");
		slider(hud, "Hide after", 2, 60, 1, () -> c.hideAfterSeconds, v -> c.hideAfterSeconds = (int) v, " s",
			"Used when “Only while gaining” is on");
		slider(hud, "Target level", 1, 200, 1, () -> Math.min(200, c.targetLevel), v -> c.targetLevel = (int) v, "",
			"Estimate time until this level");
		slider(hud, "Opacity", 20, 100, 5, () -> Math.round(c.hudOpacity * 100), v -> c.hudOpacity = (float) (v / 100.0), " %", null);
		slider(hud, "Position X", 0, 800, 2, () -> c.hudX, v -> c.hudX = (int) v, " px", null);
		slider(hud, "Position Y", 0, 450, 2, () -> c.hudY, v -> c.hudY = (int) v, " px", null);
		color(hud, "Accent", () -> c.accentColor, v -> c.accentColor = v & 0xFFFFFF, 0x7DDC9A, null);
		color(hud, "Gaining", () -> c.goodColor, v -> c.goodColor = v & 0xFFFFFF, 0x60F070, null);

		var session = section("SESSION");
		info(session, "Session XP", () -> XpPulseTracker.formatXp(XpPulseTracker.sessionTotal()));
		buttons(session, new String[] {"Reset session"}, new Runnable[] {XpPulseTracker::resetSession},
			new String[] {"Clear the session total and the rate window"});

		var keys = section("KEYS");
		keyInfo(keys, "Toggle this mod", XpPulseMod.TOGGLE);
		note(keys, "Open this menu from Mod Hub (F8) or Mod Menu. Estimates use the rolling window, so they settle after you have been gaining XP for a bit.");
	}

	@Override
	protected void save() {
		XpPulseConfig.save();
	}

	@Override
	protected String footerLeft() {
		return XpPulseMod.TOGGLE.getTranslatedKeyMessage().getString() + " toggles   ·   Esc";
	}

	@Override
	protected String footerRight() {
		return XpPulseConfig.get().enabled ? "on" : "off";
	}
}
