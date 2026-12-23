package dev.glchd.spotifyvc.core;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/** Settings + Spotify Web API tokens, saved to config/spotify_voice_chat.json. Tokens are never logged. */
public final class SvcConfig {
	public static final String[] MODES = {"Mix with Mic", "Music Only"};
	public static final String[] SPOTIFY_MODES = {"Auto", "macOS App", "Web API"};
	public static final String[] CORNERS = {"Top-Left", "Top-Right", "Bottom-Left", "Bottom-Right"};

	public boolean enabled = true;
	public boolean broadcast = false;
	public String audioDevice = "";
	public String testWavPath = "";
	public int broadcastMode = 0;
	public boolean micDucking = true;
	public double duckLevel = 0.3;
	public double musicVolume = 80;
	public boolean autoPause = true;
	public int spotifyMode = 0;
	public String clientId = "";
	public String accessToken = "";
	public String refreshToken = "";
	public long tokenExpiresAt = 0;
	public java.util.List<String> recentUris = new java.util.ArrayList<>();

	public boolean hudEnabled = true;
	public int corner = 1;
	public boolean hudOnlyWhenBroadcasting = false;
	public int accentColor = 0x1DB954;

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	private static double clamp(double v, double lo, double hi, double def) {
		if (Double.isNaN(v) || Double.isInfinite(v)) {
			return def;
		}
		return Math.max(lo, Math.min(hi, v));
	}

	public void sanitize() {
		broadcastMode = Math.floorMod(broadcastMode, MODES.length);
		spotifyMode = Math.floorMod(spotifyMode, SPOTIFY_MODES.length);
		corner = Math.floorMod(corner, CORNERS.length);
		musicVolume = clamp(musicVolume, 0, 200, 80);
		duckLevel = clamp(duckLevel, 0, 1, 0.3);
		accentColor &= 0xFFFFFF;
		if (audioDevice == null) audioDevice = "";
		if (testWavPath == null) testWavPath = "";
		if (clientId == null) clientId = "";
		if (accessToken == null) accessToken = "";
		if (refreshToken == null) refreshToken = "";
		if (recentUris == null) recentUris = new java.util.ArrayList<>();
		while (recentUris.size() > 8) {
			recentUris.remove(recentUris.size() - 1);
		}
	}

	public Mixer.Mode mode() {
		return broadcastMode == 1 ? Mixer.Mode.MUSIC_ONLY : Mixer.Mode.MIX_WITH_MIC;
	}

	public void addRecent(String uri) {
		recentUris.remove(uri);
		recentUris.add(0, uri);
		sanitize();
	}

	public static SvcConfig load(Path file) {
		try {
			if (Files.isRegularFile(file)) {
				SvcConfig c = GSON.fromJson(Files.readString(file, StandardCharsets.UTF_8), SvcConfig.class);
				if (c != null) {
					c.sanitize();
					return c;
				}
			}
		} catch (Exception ignored) {
			// fall through to defaults
		}
		return new SvcConfig();
	}

	public void save(Path file) throws java.io.IOException {
		sanitize();
		Files.createDirectories(file.getParent());
		Files.writeString(file, GSON.toJson(this), StandardCharsets.UTF_8);
	}
}
