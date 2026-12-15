package dev.glchd.portallinker;

import dev.glchd.portallinker.ui.ThemedScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import org.jspecify.annotations.Nullable;

public class PortalScreen extends ThemedScreen {
	public PortalScreen(@Nullable Screen parent) {
		super("Portal Coordinates", parent);
	}

	@Override
	protected String subtitle() {
		return "matching Nether / Overworld coordinates";
	}

	@Override
	protected void build() {
		PortalConfig c = PortalConfig.get();
		master(() -> c.enabled, v -> c.enabled = v, "Master switch (" + PortalMod.TOGGLE.getTranslatedKeyMessage().getString() + ")");

		var hud = section("HUD");
		toggle(hud, "Show HUD", () -> c.hudEnabled, v -> c.hudEnabled = v, "Linked coordinates and any remembered portal");
		slider(hud, "Opacity", 20, 100, 5, () -> Math.round(c.hudOpacity * 100), v -> c.hudOpacity = (float) (v / 100.0), " %", null);
		slider(hud, "Position X", 0, 800, 2, () -> c.hudX, v -> c.hudX = (int) v, " px", "From the left of the screen");
		slider(hud, "Position Y", 0, 450, 2, () -> c.hudY, v -> c.hudY = (int) v, " px", "From the top of the screen");
		color(hud, "Accent color", () -> c.accentColor, v -> c.accentColor = v & 0xFFFFFF, 0xC05CFF, null);

		var way = section("WAYPOINT");
		toggle(way, "Show waypoint arrow", () -> c.waypointEnabled, v -> c.waypointEnabled = v,
			"Line from the crosshair to a nearby portal, or to a remembered portal if you are on that side");
		color(way, "Waypoint color", () -> c.waypointColor, v -> c.waypointColor = v & 0xFFFFFF, 0xC05CFF, null);
		slider(way, "Recall radius", 16, 512, 8, () -> c.recallRadius, v -> c.recallRadius = (int) v, " blocks",
			"How close a remembered portal must be to the calculated exit to count as the link");

		var mem = section("MEMORY");
		info(mem, "Remembered portals", () -> Integer.toString(c.seen.size()));
		buttons(mem, new String[] {"Forget all portals"}, new Runnable[] {
			() -> {
				c.clearSeen();
				Minecraft.getInstance().gui.setScreen(new PortalScreen(parent));
			}
		}, new String[] {"Clears portals this world has seen or walked through"});

		var keys = section("KEYS");
		keyInfo(keys, "Toggle this mod", PortalMod.TOGGLE);
		note(keys, "Open this menu from Mod Hub (F8) or Mod Menu. Only Overworld and Nether are linked (×8 / ÷8). The End is left alone.");
	}

	@Override
	protected void save() {
		PortalConfig.save();
	}

	@Override
	protected String footerLeft() {
		return PortalMod.TOGGLE.getTranslatedKeyMessage().getString() + " toggles   ·   Esc";
	}

	@Override
	protected String footerRight() {
		return PortalConfig.get().seen.size() + " saved";
	}
}
