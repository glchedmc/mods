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
		note(open, "Commands: /clipstudio, /replay, /replay photo, /replay pov <preset>, /replay start, /replay stop, /replay pause, /replay marker, /replay viewer, /replay editor, /replay settings");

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

		Section au = section("Audio for clips & recordings");
		toggle(au, "Record audio with clips", () -> c().recordAudio, v -> c().recordAudio = v, "Master switch: saves game audio, Simple Voice Chat and mic audio with every clip and recording.");
		toggle(au, "Record game audio", () -> c().recordGameAudio, v -> c().recordGameAudio = v, "Mixes every sound Minecraft plays (blocks, mobs, music, UI) into the clip.");
		toggle(au, "Record Simple Voice Chat audio", () -> c().recordVoiceChat, v -> c().recordVoiceChat = v,
			dev.glchd.replaystudio.audio.AudioCapture.voicechatSeen() ? "Incoming and outgoing Simple Voice Chat voices. Voice chat detected." : "Incoming and outgoing voices. Needs Simple Voice Chat installed (optional).");
		toggle(au, "Record own microphone", () -> c().recordOwnMic, v -> c().recordOwnMic = v, "Records your system default microphone (" + dev.glchd.replaystudio.audio.AudioCapture.micStatus() + "). Leave off if Simple Voice Chat already sends your voice.");
		slider(au, "Game audio volume", 0, 2, 0.05, () -> c().gameVolume, v -> c().gameVolume = (float) v, "x", "Balance of game audio in the mixed clip track.");
		slider(au, "Voice chat volume", 0, 2, 0.05, () -> c().voiceVolume, v -> c().voiceVolume = (float) v, "x", "Balance of Simple Voice Chat in the mixed clip track.");
		slider(au, "Microphone volume", 0, 2, 0.05, () -> c().micVolume, v -> c().micVolume = (float) v, "x", "Balance of your microphone in the mixed clip track.");
		toggle(au, "Keep separate audio stems", () -> c().keepAudioStems, v -> c().keepAudioStems = v, "Also saves .game.wav, .svc.wav and .mic.wav next to each clip so Saturn can balance them separately.");
		note(au, "The mixed track is muxed into the MP4 when ffmpeg is installed. Without ffmpeg the WAV stems are still saved next to the frames.");

		Section ph = section("Photos & custom POV");
		buttons(ph, new String[] {"Take photo now", "Open photos folder"}, new Runnable[] {
			() -> {
				Minecraft.getInstance().gui.setScreen(null);
				Minecraft.getInstance().execute(dev.glchd.replaystudio.capture.PhotoCapture::request);
			},
			() -> Studio.open(dev.glchd.replaystudio.saturn.SaturnBridge.photos())
		}, new String[] {"Snaps a photo from the current POV (also F7 or /clipstudio photo).", "replaystudio/photos"});
		segmented(ph, "Photo framing", new String[] {"16:9 wide", "9:16 vertical"}, () -> c().photoVertical ? 1 : 0, v -> c().photoVertical = v == 1, "9:16 crops the centre of the screen for Shorts, Reels and Stories.");
		toggle(ph, "Hide HUD in photos", () -> c().photoHideHud, v -> c().photoHideHud = v, "Takes a clean photo without the hotbar, chat or overlays.");
		toggle(ph, "Instant save (skip review)", () -> c().photoInstantSave, v -> c().photoInstantSave = v, "Saves right away instead of opening the caption / category review.");
		toggle(ph, "Mark instant photos for Saturn", () -> c().photoSendToSaturn, v -> c().photoSendToSaturn = v, "Instant-saved photos get Saturn metadata so they show up in Saturn's Clips & Photo Studio.");
		segmented(ph, "POV", java.util.Arrays.copyOf(dev.glchd.replaystudio.core.Pov.LABELS, 7), () -> Math.min(6, dev.glchd.replaystudio.pov.PovCamera.preset()),
			v -> dev.glchd.replaystudio.pov.PovCamera.set(v), "Camera used for photos and for the rolling clip buffer.");
		segmented(ph, "Custom slot", new String[] {"Custom 1", "Custom 2", "Custom 3"}, () -> Math.max(0, dev.glchd.replaystudio.pov.PovCamera.preset() - 7),
			v -> dev.glchd.replaystudio.pov.PovCamera.set(7 + v), "Switches to a saved custom POV slot.");
		for (int i = 0; i < 3; i++) {
			final int si = i;
			dev.glchd.replaystudio.core.Pov.Slot slot = c().povSlots[i];
			slider(ph, "Custom " + (i + 1) + " right/left", -8, 8, 0.1, () -> c().povSlots[si].right, v -> c().povSlots[si].right = v, " b", "Offset to the player's right (negative = left).");
			slider(ph, "Custom " + (i + 1) + " up/down", -8, 12, 0.1, () -> c().povSlots[si].up, v -> c().povSlots[si].up = v, " b", "Offset above the eyes.");
			slider(ph, "Custom " + (i + 1) + " forward/back", -12, 12, 0.1, () -> c().povSlots[si].forward, v -> c().povSlots[si].forward = v, " b", "Negative = behind the player.");
			slider(ph, "Custom " + (i + 1) + " yaw", -180, 180, 1, () -> c().povSlots[si].yaw, v -> c().povSlots[si].yaw = v, "°", "Extra yaw.");
			slider(ph, "Custom " + (i + 1) + " pitch", -90, 90, 1, () -> c().povSlots[si].pitch, v -> c().povSlots[si].pitch = v, "°", "Extra pitch.");
			slider(ph, "Custom " + (i + 1) + " roll", -45, 45, 1, () -> c().povSlots[si].roll, v -> c().povSlots[si].roll = v, "°", "Dutch tilt.");
			slider(ph, "Custom " + (i + 1) + " FOV", 30, 130, 1, () -> c().povSlots[si].fov, v -> c().povSlots[si].fov = v, "", "Field of view.");
			toggle(ph, "Custom " + (i + 1) + " look at player", () -> c().povSlots[si].lookAtPlayer, v -> c().povSlots[si].lookAtPlayer = v, "Aim the custom camera at your player.");
		}
		keyInfo(ph, "Take photo", ReplayStudio.PHOTO);
		keyInfo(ph, "Next POV", ReplayStudio.POV_NEXT);
		keyInfo(ph, "Previous POV", ReplayStudio.POV_PREV);

		Section sat = section("Saturn Studio handoff");
		note(sat, "Every clip, recording, render and photo gets a Saturn sidecar (.json) in replaystudio/clips, replaystudio/renders and replaystudio/photos. Saturn's Clips & Photo Studio reads those folders for this instance.");
		segmented(sat, "Default category", new String[] {"Highlights", "PvP", "Build", "Funny", "Cinematic", "Other"}, () -> Math.max(0, java.util.Arrays.asList(dev.glchd.replaystudio.core.SaturnMeta.CATEGORIES).indexOf(c().saturnCategory)),
			v -> c().saturnCategory = dev.glchd.replaystudio.core.SaturnMeta.CATEGORIES[v], "Category written for new clips.");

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
