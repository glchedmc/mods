package dev.glchd.coordhider;

import dev.glchd.coordhider.ui.ThemedScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import org.jspecify.annotations.Nullable;

/** Coordinate Hider settings, in the Entity ESP style. */
public class CoordHiderScreen extends ThemedScreen {
	public CoordHiderScreen(@Nullable Screen parent) {
		super("Coordinate Hider", parent);
	}

	@Override
	protected String subtitle() {
		return "hide coordinates while you stream";
	}

	@Override
	protected void build() {
		CoordHiderConfig c = CoordHiderConfig.get();
		master(() -> c.enabled, v -> c.enabled = v, "Master switch (" + CoordHiderMod.TOGGLE.getTranslatedKeyMessage().getString() + ")");

		var mode = section("MODE");
		segmented(mode, "Display", CoordHiderConfig.Mode.values(), c::mode, c::setMode,
			"Hide replaces numbers with ???. Offset adds a saved random shift. Y only keeps the height visible.");
		toggle(mode, "Also shift Y in offset mode", () -> c.offsetY, v -> c.offsetY = v,
			"Usually you can leave Y visible; turn this on to offset or hide it too");
		info(mode, "Current offset", () -> "X " + c.offsetX + "  Z " + c.offsetZ + (c.offsetY ? "  Y " + c.offsetYAmount : ""));
		buttons(mode, new String[] {"Reroll offset"}, new Runnable[] {
			() -> {
				c.rerollOffset();
				Minecraft.getInstance().gui.setScreen(new CoordHiderScreen(parent));
			}
		}, new String[] {"Pick a new consistent fake position"});

		var extra = section("OTHER HUDS");
		toggle(extra, "Redact other HUD coordinates", () -> c.redactOtherHuds, v -> c.redactOtherHuds = v,
			"Best-effort: rewrites XYZ-looking text drawn by other client HUDs. Some custom screens may still leak.");

		var keys = section("KEYS");
		keyInfo(keys, "Toggle this mod", CoordHiderMod.TOGGLE);
		note(keys, "Open this menu from Mod Hub (F8) or Mod Menu.");
	}

	@Override
	protected void save() {
		CoordHiderConfig.save();
	}

	@Override
	protected String footerLeft() {
		return CoordHiderMod.TOGGLE.getTranslatedKeyMessage().getString() + " toggles   ·   Esc";
	}

	@Override
	protected String footerRight() {
		CoordHiderConfig c = CoordHiderConfig.get();
		return c.enabled ? c.mode().name().toLowerCase().replace('_', ' ') : "off";
	}
}
