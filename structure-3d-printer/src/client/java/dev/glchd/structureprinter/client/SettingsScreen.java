package dev.glchd.structureprinter.client;

import dev.glchd.structureprinter.client.ui.ThemedScreen;
import net.minecraft.client.gui.screens.Screen;
import org.jspecify.annotations.Nullable;

/** Look settings (Mod Menu / Mod Hub). */
public class SettingsScreen extends ThemedScreen {
	public SettingsScreen(@Nullable Screen parent) {
		super("Structure 3D Printer", parent);
	}

	@Override
	protected String subtitle() {
		return "how printers look on your screen";
	}

	@Override
	protected void build() {
		ClientConfig c = ClientConfig.get();
		master(() -> c.visuals, v -> c.visuals = v, "Draw printer gantries and outlines (also in Mod Hub, F8)");
		var s = section("LOOK");
		toggle(s, "Moving gantry and print head", () -> c.showGantry, v -> c.showGantry = v, null);
		toggle(s, "Build area outline", () -> c.showOutline, v -> c.showOutline = v, null);
		slider(s, "Draw distance", 32, 512, 16, () -> c.renderDistance, v -> c.renderDistance = (int) v, " blocks", null);
		note(s, "The printer runs on the server (or your singleplayer world). Right-click a printer to open its menu. These switches only change what you see.");
	}

	@Override
	protected void save() {
		ClientConfig.save();
	}
}
