package dev.glchd.pixelartstudio.client;

import dev.glchd.pixelartstudio.client.ui.ThemedScreen;
import dev.glchd.pixelartstudio.core.PictionaryMatch;
import dev.glchd.pixelartstudio.core.StudioConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import org.jspecify.annotations.Nullable;

/** Dark clickable settings screen for In-Game Pixel Art Studio. */
public final class SettingsScreen extends ThemedScreen {
	public SettingsScreen(@Nullable Screen parent) {
		super("In-Game Pixel Art Studio", parent);
	}

	private static StudioConfig c() {
		return PixelArtStudioClient.config();
	}

	@Override
	protected String subtitle() {
		return "Studio settings, gallery & online Pictionary";
	}

	@Override
	protected String footerRight() {
		return "config/pixelartstudio.json";
	}

	@Override
	protected int preferredWidth() {
		return 480;
	}

	@Override
	protected int preferredHeight() {
		return 340;
	}

	@Override
	protected void save() {
		PixelArtStudioClient.saveConfig();
	}

	@Override
	protected void build() {
		master(() -> c().enabled, v -> c().enabled = v, "Turns In-Game Pixel Art Studio on or off (also controlled by Mod Hub).");

		Section draw = section("Studio");
		segmented(draw, "Default canvas size", new String[] {"16x16", "24x24", "32x32"},
			() -> c().defaultSize == 32 ? 2 : c().defaultSize == 24 ? 1 : 0,
			i -> c().defaultSize = i == 2 ? 32 : i == 1 ? 24 : 16,
			"Canvas size used for a brand-new drawing.");
		toggle(draw, "Show grid lines", () -> c().showGrid, v -> c().showGrid = v, "Draw thin grid lines between pixels.");
		toggle(draw, "Show block counts", () -> c().showBlockCounts, v -> c().showBlockCounts = v, "Show the survival shopping list of blocks beside the canvas.");
		toggle(draw, "Mirror X by default", () -> c().mirror, v -> c().mirror = v, "Start with symmetric drawing on, handy for faces and emblems.");
		toggle(draw, "Sound effects", () -> c().soundEffects, v -> c().soundEffects = v, "Clicks, drawing sounds and Pictionary fanfares.");

		Section gal = section("Gallery");
		info(gal, "Saved artworks", () -> c().gallery.size() + " / " + StudioConfig.MAX_ARTWORKS);
		info(gal, "PNG exports", () -> "screenshots/pixelart/art_<time>.png");
		buttons(gal, new String[] {"Open Studio"}, new Runnable[] {
			() -> { save(); Minecraft.getInstance().gui.setScreen(new PixelArtScreen(parent)); }
		}, new String[] {"Open the pixel art studio and gallery."});

		Section on = section("Online Pictionary");
		info(on, "Secret prompts", () -> String.valueOf(PictionaryMatch.PROMPTS.length));
		info(on, "Record", () -> c().onlineWins + "W / " + c().onlineLosses + "L / " + c().onlineDraws + "D");
		info(on, "Best score", () -> String.valueOf(c().bestOnlineScore));
		buttons(on, new String[] {"Online Lobby", "Join Queue"}, new Runnable[] {
			() -> { save(); Minecraft.getInstance().gui.setScreen(new PixelArtOnlineScreen(parent)); },
			() -> { save(); Online.joinQueue(); Minecraft.getInstance().gui.setScreen(new PixelArtOnlineScreen(parent)); }
		}, new String[] {"Open the online Pictionary lobby.", "Join matchmaking for an online Pictionary match."});

		Section help = section("Commands & Keybinds");
		note(help, "/pixelart opens the studio. /pixelart queue joins Pictionary matchmaking, /pixelart online opens the lobby, /pixelart challenge <player>, /pixelart accept <player>, /pixelart decline <player>, /pixelart settings opens this screen. In the studio: B pencil, E eraser, F fill, I eyedropper, M mirror, G grid, Ctrl+Z undo, Ctrl+Y redo, right-click erases, Alt-click picks a colour.");
		keyInfo(help, "Open Studio", PixelArtStudioClient.OPEN_KEY);
		keyInfo(help, "Open Settings", PixelArtStudioClient.SETTINGS_KEY);
	}
}
