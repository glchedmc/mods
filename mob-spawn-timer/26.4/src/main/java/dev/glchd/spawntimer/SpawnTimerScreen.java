package dev.glchd.spawntimer;

import dev.glchd.spawntimer.ui.ThemedScreen;
import net.minecraft.client.gui.screens.Screen;
import org.jspecify.annotations.Nullable;

public class SpawnTimerScreen extends ThemedScreen {
	public SpawnTimerScreen(@Nullable Screen parent) {
		super("Mob Spawn Timer", parent);
	}

	@Override
	protected String subtitle() {
		return "countdown on spawners in loaded chunks";
	}

	@Override
	protected void build() {
		SpawnTimerConfig c = SpawnTimerConfig.get();
		master(() -> c.enabled, v -> c.enabled = v, "Master switch (" + SpawnTimerMod.TOGGLE.getTranslatedKeyMessage().getString() + ")");

		var show = section("DISPLAY");
		toggle(show, "Labels", () -> c.showLabels, v -> c.showLabels = v, "Mob type and countdown above each spawner");
		toggle(show, "Activation range sphere", () -> c.showSphere, v -> c.showSphere = v,
			"Wireframe of the range a player must be in for the spawner to run");
		slider(show, "Scan radius", 16, 128, 4, () -> c.radius, v -> c.radius = (int) v, " blocks", "How far away spawners are listed");
		slider(show, "Label opacity", 20, 100, 5, () -> Math.round(c.panelOpacity * 100), v -> c.panelOpacity = (float) (v / 100.0), " %", null);
		color(show, "Accent", () -> c.accentColor, v -> c.accentColor = v & 0xFFFFFF, 0x4F8CFF, null);
		color(show, "Ready / counting", () -> c.okColor, v -> c.okColor = v & 0xFFFFFF, 0x60F070, null);
		color(show, "Soon", () -> c.warnColor, v -> c.warnColor = v & 0xFFFFFF, 0xFFD84A, null);
		color(show, "Sphere", () -> c.sphereColor, v -> c.sphereColor = v & 0xFFFFFF, 0x4F8CFF, null);

		var keys = section("KEYS");
		keyInfo(keys, "Toggle this mod", SpawnTimerMod.TOGGLE);
		note(keys, "Open this menu from Mod Hub (F8) or Mod Menu. If the client was given the spawner's delay, the countdown is exact until the next spawn, then it may be a lower bound because the server picks a new random delay. Otherwise the timer is estimated from mobs you see appear.");
	}

	@Override
	protected void save() {
		SpawnTimerConfig.save();
	}

	@Override
	protected String footerLeft() {
		return SpawnTimerMod.TOGGLE.getTranslatedKeyMessage().getString() + " toggles   ·   Esc";
	}

	@Override
	protected String footerRight() {
		return SpawnTracker.current().size() + " spawners";
	}
}
