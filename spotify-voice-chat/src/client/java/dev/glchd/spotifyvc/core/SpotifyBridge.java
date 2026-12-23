package dev.glchd.spotifyvc.core;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpServer;
import java.awt.Desktop;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Supplier;

/**
 * Spotify control: the macOS Spotify desktop app through osascript (no setup), or the Spotify Web API
 * (OAuth 2.0 PKCE with a localhost callback). All network / process work runs on one background thread.
 */
public final class SpotifyBridge {
	public static final int CALLBACK_PORT = 43821;
	public static final String REDIRECT = "http://127.0.0.1:" + CALLBACK_PORT + "/callback";
	private static final String SCOPES = "user-read-currently-playing user-read-playback-state user-modify-playback-state";

	public interface Log {
		void log(String msg);
	}

	private final Supplier<SvcConfig> config;
	private final Runnable save;
	private final Log log;
	private final ExecutorService exec = Executors.newSingleThreadExecutor(r -> {
		Thread t = new Thread(r, "Spotify VC Spotify bridge");
		t.setDaemon(true);
		return t;
	});
	private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).build();

	public volatile SpotifyParse.Track now = new SpotifyParse.Track();
	public volatile long nowAt;
	public volatile String status = "";
	public volatile boolean macAppRunning;
	public volatile List<SpotifyParse.Track> results = List.of();
	public volatile String resultsFor = "";
	public volatile boolean searching;
	private volatile long lastPoll;
	private volatile boolean polling;
	private HttpServer server;
	private String verifier;
	private String state;

	public SpotifyBridge(Supplier<SvcConfig> config, Runnable save, Log log) {
		this.config = config;
		this.save = save;
		this.log = log;
	}

	public static boolean isMac() {
		return System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("mac");
	}

	public boolean webConnected() {
		SvcConfig c = config.get();
		return !c.refreshToken.isEmpty() || !c.accessToken.isEmpty();
	}

	/** Which backend is used right now: "mac", "web" or "none". */
	public String backend() {
		int mode = config.get().spotifyMode;
		if (mode == 1) {
			return isMac() ? "mac" : "none";
		}
		if (mode == 2) {
			return webConnected() ? "web" : "none";
		}
		if (isMac() && macAppRunning) {
			return "mac";
		}
		if (webConnected()) {
			return "web";
		}
		return isMac() ? "mac" : "none";
	}

	public String backendLabel() {
		return switch (backend()) {
			case "mac" -> macAppRunning ? "macOS Spotify App" : "macOS Spotify App (not running)";
			case "web" -> "Spotify Web API";
			default -> "Not connected";
		};
	}

	/** True when Spotify is known to be paused (used by Auto-Pause Broadcast). Unknown = false. */
	public boolean pausedKnown() {
		SpotifyParse.Track t = now;
		return t.known && !t.playing && System.currentTimeMillis() - nowAt < 6000;
	}

	/** Live position estimate in ms. */
	public long positionMs() {
		SpotifyParse.Track t = now;
		long p = t.positionMs;
		if (t.playing) {
			p += System.currentTimeMillis() - nowAt;
		}
		return t.durationMs > 0 ? Math.min(p, t.durationMs) : p;
	}

	/** Call regularly from the client tick; polls every 1.5 s on the background thread. */
	public void tickPoll() {
		long n = System.currentTimeMillis();
		if (polling || n - lastPoll < 1500) {
			return;
		}
		lastPoll = n;
		polling = true;
		exec.execute(() -> {
			try {
				poll();
			} catch (Exception e) {
				status = "Spotify poll failed";
			} finally {
				polling = false;
			}
		});
	}

	private void poll() throws Exception {
		if (isMac() && config.get().spotifyMode != 2) {
			macAppRunning = macRunning();
		}
		String b = backend();
		if (b.equals("mac")) {
			if (!macAppRunning) {
				now = new SpotifyParse.Track();
				nowAt = System.currentTimeMillis();
				return;
			}
			String out = osa("if application \"Spotify\" is running then\n"
				+ "tell application \"Spotify\"\n"
				+ "set d to (ASCII character 31)\n"
				+ "set s to (player state as string)\n"
				+ "if s is \"stopped\" then return \"stopped\"\n"
				+ "set t to current track\n"
				+ "return s & d & (name of t) & d & (artist of t) & d & (album of t) & d & (duration of t) & d & (player position) & d & (sound volume) & d & (id of t)\n"
				+ "end tell\n"
				+ "else\nreturn \"not running\"\nend if");
			now = SpotifyParse.parseAppleScript(out);
			nowAt = System.currentTimeMillis();
		} else if (b.equals("web")) {
			HttpResponse<String> r = api("GET", "/me/player/currently-playing", null);
			if (r.statusCode() == 200) {
				now = SpotifyParse.parseCurrentlyPlaying(r.body());
				nowAt = System.currentTimeMillis();
			} else if (r.statusCode() == 204) {
				now = new SpotifyParse.Track();
				nowAt = System.currentTimeMillis();
			}
		}
	}

	// ---------------------------------------------------------------- controls

	public void playPause() {
		control("playpause");
	}

	public void play() {
		control("play");
	}

	public void pause() {
		control("pause");
	}

	public void next() {
		control("next track");
	}

	public void previous() {
		control("previous track");
	}

	private void control(String what) {
		exec.execute(() -> {
			try {
				String b = backend();
				if (b.equals("mac")) {
					osa("tell application \"Spotify\" to " + what);
				} else if (b.equals("web")) {
					boolean playing = now.playing;
					switch (what) {
						case "playpause" -> api(playing ? "PUT" : "PUT", playing ? "/me/player/pause" : "/me/player/play", "");
						case "play" -> api("PUT", "/me/player/play", "");
						case "pause" -> api("PUT", "/me/player/pause", "");
						case "next track" -> api("POST", "/me/player/next", "");
						case "previous track" -> api("POST", "/me/player/previous", "");
						default -> {
						}
					}
				} else {
					status = "Spotify not connected";
				}
				lastPoll = 0;
			} catch (Exception e) {
				status = "Spotify control failed";
			}
		});
	}

	public void setSpotifyVolume(int vol) {
		int v = Math.max(0, Math.min(100, vol));
		exec.execute(() -> {
			try {
				String b = backend();
				if (b.equals("mac")) {
					osa("tell application \"Spotify\" to set sound volume to " + v);
				} else if (b.equals("web")) {
					api("PUT", "/me/player/volume?volume_percent=" + v, "");
				}
			} catch (Exception ignored) {
			}
		});
	}

	public void seek(long ms) {
		exec.execute(() -> {
			try {
				String b = backend();
				if (b.equals("mac")) {
					osa("tell application \"Spotify\" to set player position to " + (ms / 1000.0));
				} else if (b.equals("web")) {
					api("PUT", "/me/player/seek?position_ms=" + ms, "");
				}
			} catch (Exception ignored) {
			}
			lastPoll = 0;
		});
	}

	/** Plays a spotify URI (track/album/playlist). In macOS mode a plain text is opened as a Spotify search. */
	public void playUriOrSearch(String input) {
		String uri = SpotifyParse.toUri(input);
		if (uri.isEmpty()) {
			return;
		}
		SvcConfig c = config.get();
		c.addRecent(input.trim());
		save.run();
		exec.execute(() -> {
			try {
				String b = backend();
				if (b.equals("web") && SpotifyParse.isUri(uri) && !uri.startsWith("spotify:search:")) {
					String body;
					if (uri.startsWith("spotify:track:")) {
						body = "{\"uris\":[\"" + uri + "\"]}";
					} else {
						body = "{\"context_uri\":\"" + uri + "\"}";
					}
					HttpResponse<String> r = api("PUT", "/me/player/play", body);
					status = r.statusCode() < 300 ? "Playing" : r.statusCode() == 404 ? "No active Spotify device - open Spotify first" : "Play failed (" + r.statusCode() + ")";
				} else if (isMac()) {
					String target = SpotifyParse.isUri(uri) ? uri : SpotifyParse.searchUri(uri);
					osa("tell application \"Spotify\"\nactivate\nend tell\nopen location \"" + target.replace("\"", "") + "\"");
					if (SpotifyParse.isUri(uri) && uri.startsWith("spotify:track:")) {
						Thread.sleep(700);
						osa("tell application \"Spotify\" to play");
					}
					status = "Sent to Spotify app";
				} else if (b.equals("none")) {
					status = "Connect Spotify first";
				}
				lastPoll = 0;
			} catch (Exception e) {
				status = "Could not play";
			}
		});
	}

	public void search(String query) {
		if (query == null || query.isBlank()) {
			results = List.of();
			resultsFor = "";
			return;
		}
		searching = true;
		exec.execute(() -> {
			try {
				if (backend().equals("web")) {
					HttpResponse<String> r = api("GET", "/search?type=track&limit=12&q=" + enc(query), null);
					results = r.statusCode() == 200 ? SpotifyParse.parseSearch(r.body()) : List.of();
					resultsFor = query;
					if (r.statusCode() != 200) {
						status = "Search failed (" + r.statusCode() + ")";
					}
				} else {
					resultsFor = query;
					results = List.of();
				}
			} catch (Exception e) {
				status = "Search failed";
			} finally {
				searching = false;
			}
		});
	}

	// ---------------------------------------------------------------- macOS

	private boolean macRunning() {
		try {
			Process p = new ProcessBuilder("pgrep", "-x", "Spotify").redirectErrorStream(true).start();
			boolean done = p.waitFor(3, java.util.concurrent.TimeUnit.SECONDS);
			return done && p.exitValue() == 0;
		} catch (Exception e) {
			return false;
		}
	}

	private String osa(String script) throws Exception {
		Process p = new ProcessBuilder("osascript", "-e", script).redirectErrorStream(true).start();
		String out;
		try (InputStream in = p.getInputStream()) {
			out = new String(in.readAllBytes(), StandardCharsets.UTF_8);
		}
		if (!p.waitFor(5, java.util.concurrent.TimeUnit.SECONDS)) {
			p.destroyForcibly();
		}
		return out;
	}

	// ---------------------------------------------------------------- Web API

	private static String enc(String s) {
		return URLEncoder.encode(s, StandardCharsets.UTF_8);
	}

	private HttpResponse<String> api(String method, String path, String body) throws Exception {
		ensureToken();
		HttpResponse<String> r = apiOnce(method, path, body);
		if (r.statusCode() == 401) {
			refresh();
			r = apiOnce(method, path, body);
		}
		return r;
	}

	private HttpResponse<String> apiOnce(String method, String path, String body) throws Exception {
		HttpRequest.Builder b = HttpRequest.newBuilder(URI.create("https://api.spotify.com/v1" + path))
			.timeout(Duration.ofSeconds(8))
			.header("Authorization", "Bearer " + config.get().accessToken);
		if (body == null) {
			b.method(method, HttpRequest.BodyPublishers.noBody());
		} else if (body.isEmpty()) {
			b.method(method, HttpRequest.BodyPublishers.noBody()).header("Content-Length", "0");
		} else {
			b.method(method, HttpRequest.BodyPublishers.ofString(body)).header("Content-Type", "application/json");
		}
		return http.send(b.build(), HttpResponse.BodyHandlers.ofString());
	}

	private void ensureToken() throws Exception {
		SvcConfig c = config.get();
		if (c.accessToken.isEmpty() || System.currentTimeMillis() > c.tokenExpiresAt - 60_000) {
			refresh();
		}
	}

	private synchronized void refresh() throws Exception {
		SvcConfig c = config.get();
		if (c.refreshToken.isEmpty() || c.clientId.isEmpty()) {
			return;
		}
		String form = "grant_type=refresh_token&refresh_token=" + enc(c.refreshToken) + "&client_id=" + enc(c.clientId);
		HttpResponse<String> r = token(form);
		if (r.statusCode() == 200) {
			storeTokens(r.body());
		} else {
			status = "Spotify login expired - connect again";
		}
	}

	private HttpResponse<String> token(String form) throws Exception {
		HttpRequest req = HttpRequest.newBuilder(URI.create("https://accounts.spotify.com/api/token"))
			.timeout(Duration.ofSeconds(10))
			.header("Content-Type", "application/x-www-form-urlencoded")
			.POST(HttpRequest.BodyPublishers.ofString(form)).build();
		return http.send(req, HttpResponse.BodyHandlers.ofString());
	}

	private void storeTokens(String json) {
		JsonObject o = JsonParser.parseString(json).getAsJsonObject();
		SvcConfig c = config.get();
		if (o.has("access_token")) {
			c.accessToken = o.get("access_token").getAsString();
		}
		if (o.has("refresh_token")) {
			c.refreshToken = o.get("refresh_token").getAsString();
		}
		long exp = o.has("expires_in") ? o.get("expires_in").getAsLong() : 3600;
		c.tokenExpiresAt = System.currentTimeMillis() + exp * 1000;
		save.run();
	}

	public static String challenge(String verifier) throws Exception {
		byte[] h = MessageDigest.getInstance("SHA-256").digest(verifier.getBytes(StandardCharsets.US_ASCII));
		return Base64.getUrlEncoder().withoutPadding().encodeToString(h);
	}

	private static String random(int n) {
		byte[] b = new byte[n];
		new SecureRandom().nextBytes(b);
		return Base64.getUrlEncoder().withoutPadding().encodeToString(b);
	}

	/** Starts the PKCE login: opens the browser and waits for the localhost callback. */
	public String connect() {
		SvcConfig c = config.get();
		if (c.clientId.isBlank()) {
			return "Enter your Spotify Client ID first";
		}
		try {
			verifier = random(64);
			state = random(12);
			startServer();
			String url = "https://accounts.spotify.com/authorize?response_type=code&client_id=" + enc(c.clientId.trim())
				+ "&scope=" + enc(SCOPES) + "&redirect_uri=" + enc(REDIRECT)
				+ "&code_challenge_method=S256&code_challenge=" + challenge(verifier) + "&state=" + state;
			openBrowser(url);
			status = "Waiting for Spotify login in your browser...";
			return null;
		} catch (Exception e) {
			status = "Could not start Spotify login: " + e.getClass().getSimpleName();
			return status;
		}
	}

	public void disconnect() {
		SvcConfig c = config.get();
		c.accessToken = "";
		c.refreshToken = "";
		c.tokenExpiresAt = 0;
		save.run();
		status = "Disconnected from Spotify Web API";
	}

	private void openBrowser(String url) throws Exception {
		String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
		try {
			if (os.contains("mac")) {
				new ProcessBuilder("open", url).start();
				return;
			} else if (os.contains("win")) {
				new ProcessBuilder("rundll32", "url.dll,FileProtocolHandler", url).start();
				return;
			} else {
				new ProcessBuilder("xdg-open", url).start();
				return;
			}
		} catch (Exception ignored) {
		}
		if (Desktop.isDesktopSupported()) {
			Desktop.getDesktop().browse(URI.create(url));
		}
	}

	private synchronized void startServer() throws Exception {
		if (server != null) {
			return;
		}
		HttpServer s = HttpServer.create(new InetSocketAddress("127.0.0.1", CALLBACK_PORT), 0);
		s.createContext("/callback", ex -> {
			String q = ex.getRequestURI().getRawQuery();
			String code = param(q, "code");
			String st = param(q, "state");
			String msg;
			if (code != null && state != null && state.equals(st)) {
				try {
					String form = "grant_type=authorization_code&code=" + enc(code) + "&redirect_uri=" + enc(REDIRECT)
						+ "&client_id=" + enc(config.get().clientId.trim()) + "&code_verifier=" + enc(verifier);
					HttpResponse<String> r = token(form);
					if (r.statusCode() == 200) {
						storeTokens(r.body());
						status = "Spotify connected";
						msg = "Spotify connected! You can close this tab and go back to Minecraft.";
						lastPoll = 0;
					} else {
						status = "Spotify login failed (" + r.statusCode() + ")";
						msg = "Spotify login failed.";
					}
				} catch (Exception e) {
					status = "Spotify login failed";
					msg = "Spotify login failed.";
				}
			} else {
				msg = "Spotify login was cancelled.";
				status = msg;
			}
			byte[] bytes = ("<html><body style='background:#121212;color:#fff;font-family:sans-serif;text-align:center;padding-top:80px'><h2 style='color:#1DB954'>" + msg + "</h2></body></html>").getBytes(StandardCharsets.UTF_8);
			ex.getResponseHeaders().add("Content-Type", "text/html; charset=utf-8");
			ex.sendResponseHeaders(200, bytes.length);
			ex.getResponseBody().write(bytes);
			ex.close();
		});
		s.setExecutor(exec);
		s.start();
		server = s;
	}

	public static String param(String query, String key) {
		if (query == null) {
			return null;
		}
		for (String kv : query.split("&")) {
			int i = kv.indexOf('=');
			if (i > 0 && kv.substring(0, i).equals(key)) {
				return java.net.URLDecoder.decode(kv.substring(i + 1), StandardCharsets.UTF_8);
			}
		}
		return null;
	}

	public List<String> recent() {
		return new ArrayList<>(config.get().recentUris);
	}
}
