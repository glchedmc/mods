package dev.glchd.discordvc.core;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.Consumer;

/** Settings, saved as JSON. Path is injected so unit tests can use a temp folder. */
public final class DvcConfig {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	/** Master switch. Off = the mod never touches Discord or Simple Voice Chat. */
	public boolean enabled = true;
	/** Mode restored when the game starts. */
	public String startMode = "BOTH";
	/** Remember the last mode across restarts instead of using startMode. */
	public boolean rememberMode = true;
	public String lastMode = "BOTH";
	/** What push-to-switch switches to while held: AUTO, DISCORD, VOICE_CHAT, BOTH, MUTED. */
	public String holdTarget = "AUTO";
	/** Cycle order includes Muted. */
	public boolean cycleIncludesMuted = true;
	/** Show an action-bar message when the mode changes. */
	public boolean switchMessage = true;

	// Discord
	/** AUTO, RPC, HOTKEY. AUTO = RPC when connected and authorized, otherwise the hotkey fallback. */
	public String discordControl = "AUTO";
	public String clientId = "";
	public String clientSecret = "";
	public String accessToken = "";
	public String refreshToken = "";
	public long tokenExpiresAt = 0;
	/** Discord's own mute toggle keybind, used by the hotkey fallback (Discord default: none, set one in Discord). */
	public String discordMuteHotkey = "";
	/** Discord's own deafen toggle keybind, used by the hotkey fallback. */
	public String discordDeafenHotkey = "";
	/** Discord input volume 0..100 (last value set from the mod). */
	public double discordInputVolume = 100;
	/** Discord output volume 0..200 (last value set from the mod). */
	public double discordOutputVolume = 100;
	public boolean discordDeafen = false;

	// Simple Voice Chat
	/** Also silence outgoing SVC frames while the SVC mic is off (belt and braces next to SVC's own mute). */
	public boolean silenceSvcFrames = true;

	// Ducking
	/** Lower Discord output while someone talks in Simple Voice Chat. */
	public boolean duckDiscordOnVc = true;
	/** Lower Simple Voice Chat output while someone talks in Discord. */
	public boolean duckVcOnDiscord = false;
	/** How much to lower, percent. */
	public double duckAmount = 60;
	/** Keep ducking this long after speech stops, ms. */
	public int duckHoldMs = 600;

	// HUD
	public boolean hudEnabled = true;
	/** 0 top-left, 1 top-right, 2 bottom-left, 3 bottom-right. */
	public int hudCorner = 0;
	public int hudOffsetX = 4;
	public int hudOffsetY = 4;
	public boolean hudShowSpeakers = true;
	public boolean hudShowMeters = true;
	public boolean hudOnlyInCall = false;
	public int hudColor = 0x5865F2;

	// meters
	/** Listen to the system microphone for the live input meter (shared mode, read only). */
	public boolean micMeter = true;

	public DvcConfig copy() {
		return GSON.fromJson(GSON.toJson(this), DvcConfig.class);
	}

	public void sanitize() {
		startMode = MicMode.parse(startMode, MicMode.BOTH).name();
		lastMode = MicMode.parse(lastMode, MicMode.BOTH).name();
		if (holdTarget == null || !(holdTarget.equals("AUTO") || isMode(holdTarget))) {
			holdTarget = "AUTO";
		}
		if (discordControl == null || !(discordControl.equals("AUTO") || discordControl.equals("RPC") || discordControl.equals("HOTKEY"))) {
			discordControl = "AUTO";
		}
		clientId = nz(clientId).trim();
		clientSecret = nz(clientSecret).trim();
		accessToken = nz(accessToken);
		refreshToken = nz(refreshToken);
		discordMuteHotkey = nz(discordMuteHotkey).trim();
		discordDeafenHotkey = nz(discordDeafenHotkey).trim();
		discordInputVolume = clamp(discordInputVolume, 0, 100);
		discordOutputVolume = clamp(discordOutputVolume, 0, 200);
		duckAmount = clamp(duckAmount, 0, 100);
		duckHoldMs = (int) clamp(duckHoldMs, 0, 5000);
		hudCorner = (int) clamp(hudCorner, 0, 3);
		hudOffsetX = (int) clamp(hudOffsetX, 0, 400);
		hudOffsetY = (int) clamp(hudOffsetY, 0, 400);
		hudColor &= 0xFFFFFF;
	}

	private static boolean isMode(String s) {
		for (MicMode m : MicMode.values()) {
			if (m.name().equals(s)) {
				return true;
			}
		}
		return false;
	}

	private static String nz(String s) {
		return s == null ? "" : s;
	}

	private static double clamp(double v, double lo, double hi) {
		if (Double.isNaN(v)) {
			return lo;
		}
		return Math.max(lo, Math.min(hi, v));
	}

	public static DvcConfig load(Path f, Consumer<String> log) {
		DvcConfig c = new DvcConfig();
		if (Files.exists(f)) {
			try {
				DvcConfig r = GSON.fromJson(Files.readString(f), DvcConfig.class);
				if (r != null) {
					c = r;
				}
			} catch (Exception e) {
				log.accept("Could not read " + f + ", using defaults: " + e);
			}
		}
		c.sanitize();
		return c;
	}

	public static void save(Path f, DvcConfig c, Consumer<String> log) {
		c.sanitize();
		try {
			Files.createDirectories(f.toAbsolutePath().getParent());
			Path tmp = f.resolveSibling(f.getFileName() + ".tmp");
			Files.writeString(tmp, GSON.toJson(c));
			Files.move(tmp, f, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
		} catch (Exception e) {
			log.accept("Could not save " + f + ": " + e);
		}
	}
}
