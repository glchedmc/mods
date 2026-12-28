package dev.glchd.replaystudio.social;

import com.sun.net.httpserver.HttpServer;
import java.awt.Desktop;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/**
 * OAuth 2.0 authorization-code flow with PKCE (S256) and a local loopback callback server on
 * {@code http://127.0.0.1:<port>/callback}. Opens the user's browser when they click Connect.
 */
public final class OAuthLoopback {
	public static volatile boolean openBrowser = true;
	public static volatile String lastAuthUrl = "";

	public static final class Tokens {
		public String accessToken = "";
		public String refreshToken = "";
		public long expiresAt;
		public String scope = "";
		public String raw = "";
	}

	private OAuthLoopback() {
	}

	public static String randomString(int bytes) {
		byte[] b = new byte[bytes];
		new SecureRandom().nextBytes(b);
		return Base64.getUrlEncoder().withoutPadding().encodeToString(b);
	}

	public static String challengeS256(String verifier) {
		try {
			byte[] d = MessageDigest.getInstance("SHA-256").digest(verifier.getBytes(StandardCharsets.US_ASCII));
			return Base64.getUrlEncoder().withoutPadding().encodeToString(d);
		} catch (Exception e) {
			throw new IllegalStateException(e);
		}
	}

	public static Map<String, String> query(String q) {
		Map<String, String> m = new LinkedHashMap<>();
		if (q == null) return m;
		for (String kv : q.split("&")) {
			int i = kv.indexOf('=');
			if (i < 0) continue;
			m.put(URLDecoder.decode(kv.substring(0, i), StandardCharsets.UTF_8), URLDecoder.decode(kv.substring(i + 1), StandardCharsets.UTF_8));
		}
		return m;
	}

	public static void browse(String url) {
		lastAuthUrl = url;
		if (!openBrowser) return;
		try {
			if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
				Desktop.getDesktop().browse(URI.create(url));
				return;
			}
		} catch (Exception ignored) {
		}
		String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
		try {
			if (os.contains("mac")) new ProcessBuilder("open", url).start();
			else if (os.contains("win")) new ProcessBuilder("rundll32", "url.dll,FileProtocolHandler", url).start();
			else new ProcessBuilder("xdg-open", url).start();
		} catch (Exception ignored) {
		}
	}

	/**
	 * Runs the loopback flow. {@code authUrlBase} gets the query parameters appended.
	 * extraAuthParams may contain e.g. access_type=offline.
	 */
	public static Tokens authorize(String authUrlBase, String tokenUrl, String clientId, String clientSecret, String scope,
			Map<String, String> extraAuthParams, Map<String, String> extraTokenParams, boolean pkce, boolean basicAuth, long timeoutSec) throws IOException {
		HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		int port = server.getAddress().getPort();
		String redirect = "http://127.0.0.1:" + port + "/callback";
		String state = randomString(16);
		String verifier = randomString(48);
		CompletableFuture<Map<String, String>> got = new CompletableFuture<>();
		server.createContext("/callback", ex -> {
			Map<String, String> q = query(ex.getRequestURI().getRawQuery());
			boolean ok = q.containsKey("code") && state.equals(q.get("state"));
			String html = "<html><body style='background:#101016;color:#e8e8f0;font-family:sans-serif;text-align:center;padding-top:80px'>"
				+ "<h2>" + (ok ? "Connected! You can go back to Minecraft." : "Connection failed: " + q.getOrDefault("error", "state mismatch")) + "</h2>"
				+ "<p>Replay and Clip Studio by GLCHD and Grok</p></body></html>";
			byte[] b = html.getBytes(StandardCharsets.UTF_8);
			ex.getResponseHeaders().add("Content-Type", "text/html; charset=utf-8");
			ex.sendResponseHeaders(200, b.length);
			try (OutputStream o = ex.getResponseBody()) {
				o.write(b);
			}
			if (q.containsKey("code") || q.containsKey("error")) got.complete(q);
		});
		server.start();
		try {
			StringBuilder u = new StringBuilder(authUrlBase).append(authUrlBase.contains("?") ? "&" : "?");
			Map<String, String> p = new LinkedHashMap<>();
			p.put("response_type", "code");
			p.put("client_id", clientId);
			p.put("redirect_uri", redirect);
			if (scope != null && !scope.isBlank()) p.put("scope", scope);
			p.put("state", state);
			if (pkce) {
				p.put("code_challenge", challengeS256(verifier));
				p.put("code_challenge_method", "S256");
			}
			if (extraAuthParams != null) p.putAll(extraAuthParams);
			u.append(Http.formEncode(p));
			browse(u.toString());
			Map<String, String> q;
			try {
				q = got.get(timeoutSec, TimeUnit.SECONDS);
			} catch (Exception e) {
				throw new IOException("Timed out waiting for the browser sign-in");
			}
			if (!q.containsKey("code")) throw new IOException("Sign-in was cancelled: " + q.getOrDefault("error", "no code"));
			if (!state.equals(q.get("state"))) throw new IOException("OAuth state mismatch");
			Map<String, String> f = new LinkedHashMap<>();
			f.put("grant_type", "authorization_code");
			f.put("code", q.get("code"));
			f.put("redirect_uri", redirect);
			if (pkce) f.put("code_verifier", verifier);
			if (!basicAuth) {
				f.put("client_id", clientId);
				if (clientSecret != null && !clientSecret.isBlank()) f.put("client_secret", clientSecret);
			}
			if (extraTokenParams != null) f.putAll(extraTokenParams);
			return tokenRequest(tokenUrl, f, basicAuth ? clientId : null, basicAuth ? clientSecret : null);
		} finally {
			server.stop(0);
		}
	}

	public static Tokens refresh(String tokenUrl, String clientId, String clientSecret, String refreshToken, boolean basicAuth) throws IOException {
		Map<String, String> f = new LinkedHashMap<>();
		f.put("grant_type", "refresh_token");
		f.put("refresh_token", refreshToken);
		if (!basicAuth) {
			f.put("client_id", clientId);
			if (clientSecret != null && !clientSecret.isBlank()) f.put("client_secret", clientSecret);
		}
		Tokens t = tokenRequest(tokenUrl, f, basicAuth ? clientId : null, basicAuth ? clientSecret : null);
		if (t.refreshToken.isBlank()) t.refreshToken = refreshToken;
		return t;
	}

	static Tokens tokenRequest(String tokenUrl, Map<String, String> form, String basicId, String basicSecret) throws IOException {
		Map<String, String> h = new LinkedHashMap<>();
		h.put("Accept", "application/json");
		if (basicId != null) {
			String s = basicId + ":" + (basicSecret == null ? "" : basicSecret);
			h.put("Authorization", "Basic " + Base64.getEncoder().encodeToString(s.getBytes(StandardCharsets.UTF_8)));
		}
		Http.Resp r = Http.form(tokenUrl, h, form);
		if (!r.ok()) throw new IOException("Token request failed: " + Json.errorText(r.status, r.body()));
		com.google.gson.JsonObject o = Json.parse(r.body());
		Tokens t = new Tokens();
		t.accessToken = Json.str(o, "access_token", "");
		t.refreshToken = Json.str(o, "refresh_token", "");
		t.scope = Json.str(o, "scope", "");
		t.expiresAt = System.currentTimeMillis() + Json.num(o, "expires_in", 3600) * 1000L;
		t.raw = r.body();
		if (t.accessToken.isBlank()) throw new IOException("Token response had no access_token");
		return t;
	}

	/** Stores tokens for a platform. */
	public static void store(String platform, Tokens t) {
		Accounts.set(platform, "accessToken", t.accessToken);
		if (!t.refreshToken.isBlank()) Accounts.set(platform, "refreshToken", t.refreshToken);
		Accounts.set(platform, "expiresAt", Long.toString(t.expiresAt));
		Accounts.save();
	}

	/** Returns a valid access token, refreshing it when expired (if a refresh token exists). */
	public static String validToken(String platform, String tokenUrl, boolean basicAuth) throws IOException {
		String at = Accounts.s(platform, "accessToken");
		String rt = Accounts.s(platform, "refreshToken");
		long exp = 0;
		try {
			exp = Long.parseLong(Accounts.s(platform, "expiresAt"));
		} catch (Exception ignored) {
		}
		if (!rt.isBlank() && (at.isBlank() || (exp > 0 && System.currentTimeMillis() > exp - 60_000))) {
			Tokens t = refresh(tokenUrl, Accounts.s(platform, "clientId"), Accounts.s(platform, "clientSecret"), rt, basicAuth);
			store(platform, t);
			return t.accessToken;
		}
		if (at.isBlank()) throw new IOException(Accounts.label(platform) + " is not connected");
		return at;
	}
}
