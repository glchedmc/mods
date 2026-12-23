package dev.glchd.replaystudio.screen;

import dev.glchd.replaystudio.Config;
import dev.glchd.replaystudio.ReplayStudio;
import dev.glchd.replaystudio.Studio;
import dev.glchd.replaystudio.capture.Capture;
import dev.glchd.replaystudio.ui.ThemedScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import org.jspecify.annotations.Nullable;

/** Dark settings menu: clipping, auto clips, replays, HUD, ffmpeg and keys. */
public class ConfigScreen extends ThemedScreen {
	public ConfigScreen(@Nullable Screen parent) {
		super("Replay and Clip Studio", parent);
	}

	private static Config c() {
		return Config.get();
	}

	@Override
	protected String subtitle() {
		return "replays, clips and rendering";
	}

	@Override
	protected String footerRight() {
		return Studio.hasFfmpeg() ? "ffmpeg ready" : "no ffmpeg: JPEG/PNG frames";
	}

	@Override
	protected int preferredWidth() {
		return 460;
	}

	@Override
	protected int preferredHeight() {
		return 330;
	}

	@Override
	protected void save() {
		Config.save();
	}

	@Override
	protected void build() {
		master(() -> c().enabled, v -> c().enabled = v, "Turn the whole mod on or off (also in Mod Hub, F8).");

		Section open = section("Studio & Quick Controls");
		buttons(open, new String[] {"Replay Library", "Watch Latest", "Edit Latest", "Open Folder"}, new Runnable[] {
			() -> Minecraft.getInstance().gui.setScreen(new GalleryScreen(this, 1)),
			() -> dev.glchd.replaystudio.replay.Playback.openLatest(this, true),
			() -> dev.glchd.replaystudio.replay.Playback.openLatest(this, false),
			() -> Studio.open(Studio.root())
		}, new String[] {"Browse saved replays, clips and renders.", "Open your newest replay in the Replay Viewer.", "Open your newest replay in the Full Editor.", "Open .minecraft/replaystudio"});
		note(open, "Commands: /replay, /replay start, /replay stop, /replay pause, /replay marker, /replay viewer, /replay editor, /replay settings");

		Section clip = section("Clip buffer (no OBS needed)");
		toggle(clip, "Keep a rolling clip buffer", () -> c().clipBuffer, v -> c().clipBuffer = v,
			"Keeps the last N seconds of gameplay in memory (compressed) so Save Clip can write them to a file.");
		slider(clip, "Clip length", 15, 120, 5, () -> c().clipSeconds, v -> c().clipSeconds = (int) v, "s", "How many seconds Save Clip keeps.");
		segmented(clip, "Frame rate", new String[] {"20", "30", "60"}, () -> c().clipFps == 20 ? 0 : c().clipFps == 60 ? 2 : 1,
			i -> c().clipFps = i == 0 ? 20 : i == 2 ? 60 : 30, "Frames per second for clips and video recording.");
		segmented(clip, "Quality", Config.QUALITY, () -> c().clipQuality, i -> c().clipQuality = i,
			"Resolution and JPEG quality of buffered frames. Higher = more memory and CPU.");
		slider(clip, "Memory cap", 100, 4000, 50, () -> c().maxBufferMb, v -> c().maxBufferMb = (int) v, " MB",
			"The buffer never uses more than this; the oldest frames go first.");
		toggle(clip, "Include HUD", () -> c().clipIncludeHud, v -> c().clipIncludeHud = v, "Off = only the world (no hotbar, chat or menus).");
		toggle(clip, "Save clips as 9:16 (Shorts/TikTok)", () -> c().clipVertical, v -> c().clipVertical = v,
			"Crops the centre 9:16 strip when the clip is encoded (needs ffmpeg).");
		info(clip, "Buffered now", () -> String.format(java.util.Locale.ROOT, "%.0f s, %s", Capture.ring().seconds(), Studio.fmtSize(Capture.ring().bytes())));
		keyInfo(clip, "Save clip", ReplayStudio.SAVE_CLIP);
		keyInfo(clip, "Start/stop video recording", ReplayStudio.VIDEO);

		Section auto = section("Auto clips");
		toggle(auto, "Auto clips", () -> c().autoClips, v -> c().autoClips = v, "Save a clip by itself when something big happens.");
		toggle(auto, "Kills", () -> c().autoKill, v -> c().autoKill = v, "Something you hit dies, or a death message names you as the killer.");
		toggle(auto, "Your deaths", () -> c().autoDeath, v -> c().autoDeath = v, null);
		toggle(auto, "Goal and challenge advancements", () -> c().autoAdvancement, v -> c().autoAdvancement = v, "Normal task advancements don't count.");
		toggle(auto, "Rare ores (diamond, emerald, ancient debris)", () -> c().autoOre, v -> c().autoOre = v, "When a rare ore you were mining breaks.");
		slider(auto, "Wait after the moment", 0, 10, 1, () -> c().autoDelay, v -> c().autoDelay = (int) v, "s", "Keeps a few seconds of aftermath in the clip.");
		slider(auto, "Cooldown", 0, 120, 5, () -> c().autoCooldown, v -> c().autoCooldown = (int) v, "s", "Minimum time between auto clips.");

		Section rep = section("Replays");
		toggle(rep, "Auto-record replays", () -> c().autoRecord, v -> c().autoRecord = v, "Start a replay every time you join a world or server.");
		slider(rep, "Record radius", 16, 256, 8, () -> c().recordRadius, v -> c().recordRadius = (int) v, " blocks", "Entities further away aren't recorded.");
		slider(rep, "Free camera speed", 1, 50, 1, () -> c().flySpeed, v -> c().flySpeed = v, " b/s", "Ctrl flies 4x faster in the editor.");
		keyInfo(rep, "Start/stop replay", ReplayStudio.REPLAY);
		keyInfo(rep, "Add marker while recording", ReplayStudio.MARKER);
		keyInfo(rep, "Open Clips & Replays", ReplayStudio.STUDIO);

		Section hud = section("HUD & Menus");
		toggle(hud, "Show REC indicators", () -> c().showHud, v -> c().showHud = v, "Shows the pulsing recording pill and timer while recording.");
		toggle(hud, "Pause menu Start/Stop Replay buttons", () -> c().pauseMenuButtons, v -> c().pauseMenuButtons = v, "Adds one-click Start/Stop Replay and Replay Studio buttons on the Esc Pause screen.");
		toggle(hud, "Title screen Replay Studio button", () -> c().titleMenuButton, v -> c().titleMenuButton = v, "Adds a Replay Studio button on the main menu.");

		Section ff = section("ffmpeg");
		note(ff, "MP4 clips and renders use the ffmpeg program on your computer (Mac: brew install ffmpeg). Without it, clips are saved as JPEG frames and renders as PNG frames.");
		info(ff, "Status", Studio::ffmpegStatus);
		textField(ff, "Custom path", () -> c().ffmpegPath, v -> c().ffmpegPath = v, "/opt/homebrew/bin/ffmpeg", 300, "Leave empty to search PATH and the usual places.");
		buttons(ff, new String[] {"Check again"}, new Runnable[] {() -> {
			Config.save();
			Thread t = new Thread(Studio::probe, "Replay Studio ffmpeg probe");
			t.setDaemon(true);
			t.start();
		}}, null);
	}
}
