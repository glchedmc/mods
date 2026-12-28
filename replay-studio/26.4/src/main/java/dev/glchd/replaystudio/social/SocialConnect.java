package dev.glchd.replaystudio.social;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.Map;

/** "Connect" actions for the Connected Accounts screen: OAuth loopback sign-ins and credential checks. */
public final class SocialConnect {
	private SocialConnect() {
	}

	public static String connect(String platform) throws Exception {
		switch (platform) {
			case "youtube": {
				need(platform, "clientId", "Google OAuth client ID (Desktop app) from console.cloud.google.com");
				OAuthLoopback.Tokens t = OAuthLoopback.authorize(Endpoints.googleAuth, Endpoints.googleToken, Accounts.s(platform, "clientId"),
					Accounts.s(platform, "clientSecret"), "https://www.googleapis.com/auth/youtube.upload https://www.googleapis.com/auth/youtube.readonly",
					Map.of("access_type", "offline", "prompt", "consent"), null, true, false, 300);
				OAuthLoopback.store(platform, t);
				return Publishers.get(platform).test();
			}
			case "x": {
				need(platform, "clientId", "X OAuth 2.0 Client ID from developer.x.com");
				OAuthLoopback.Tokens t = OAuthLoopback.authorize(Endpoints.xAuth, Endpoints.xToken, Accounts.s(platform, "clientId"),
					Accounts.s(platform, "clientSecret"), "tweet.read tweet.write users.read media.write offline.access", null, null, true,
					!Accounts.s(platform, "clientSecret").isBlank(), 300);
				OAuthLoopback.store(platform, t);
				return Publishers.get(platform).test();
			}
			case "instagram": {
				if (Accounts.s(platform, "loginType").equals("instagram")) {
					need(platform, "clientId", "Instagram App ID");
					OAuthLoopback.Tokens t = OAuthLoopback.authorize(Endpoints.instagramAuth, Endpoints.instagramToken, Accounts.s(platform, "clientId"),
						Accounts.s(platform, "clientSecret"), "instagram_business_basic,instagram_business_content_publish", null, null, false, false, 300);
					String shortTok = t.accessToken;
					// exchange for a long-lived token
					try {
						Http.Resp ll = Http.get(Endpoints.instagramGraph.replace("/v21.0", "") + "/access_token?grant_type=ig_exchange_token&client_secret="
							+ Json.enc(Accounts.s(platform, "clientSecret")) + "&access_token=" + Json.enc(shortTok), null);
						if (ll.ok()) t.accessToken = Json.str(Json.parse(ll.body()), "access_token", shortTok);
					} catch (Exception ignored) {
					}
					Accounts.set(platform, "accessToken", t.accessToken);
					Http.Resp me = Http.get(Endpoints.instagramGraph + "/me?fields=user_id,username&access_token=" + Json.enc(t.accessToken), null);
					if (me.ok()) {
						JsonObject o = Json.parse(me.body());
						String uid = Json.str(o, "user_id", Json.str(o, "id", ""));
						if (!uid.isBlank()) Accounts.set(platform, "igUserId", uid);
					}
					Accounts.save();
					return Publishers.get(platform).test();
				}
				need(platform, "clientId", "Meta App ID from developers.facebook.com");
				OAuthLoopback.Tokens t = OAuthLoopback.authorize(Endpoints.metaAuth, Endpoints.metaGraph + "/oauth/access_token", Accounts.s(platform, "clientId"),
					Accounts.s(platform, "clientSecret"), "instagram_basic,instagram_content_publish,pages_show_list,pages_read_engagement,business_management",
					null, null, false, false, 300);
				String tok = t.accessToken;
				try {
					Http.Resp ll = Http.get(Endpoints.metaGraph + "/oauth/access_token?grant_type=fb_exchange_token&client_id=" + Json.enc(Accounts.s(platform, "clientId"))
						+ "&client_secret=" + Json.enc(Accounts.s(platform, "clientSecret")) + "&fb_exchange_token=" + Json.enc(tok), null);
					if (ll.ok()) tok = Json.str(Json.parse(ll.body()), "access_token", tok);
				} catch (Exception ignored) {
				}
				Accounts.set(platform, "accessToken", tok);
				if (Accounts.s(platform, "igUserId").isBlank()) {
					Http.Resp pages = Http.get(Endpoints.metaGraph + "/me/accounts?fields=instagram_business_account,name&access_token=" + Json.enc(tok), null);
					if (pages.ok()) {
						for (var e : Json.arr(Json.parse(pages.body()), "data")) {
							JsonObject pg = e.getAsJsonObject();
							String ig = Json.path(pg, "instagram_business_account", "id");
							if (!ig.isBlank()) {
								Accounts.set(platform, "igUserId", ig);
								break;
							}
						}
					}
				}
				Accounts.save();
				if (Accounts.s(platform, "igUserId").isBlank()) throw new Exception("Signed in, but no Instagram professional account linked to a Facebook Page was found. Enter the IG User ID manually.");
				return Publishers.get(platform).test();
			}
			case "tiktok": {
				need(platform, "clientId", "TikTok client key from developers.tiktok.com");
				String verifier = OAuthLoopback.randomString(48);
				// TikTok calls the client id "client_key" and uses a hex SHA-256 challenge.
				OAuthLoopback.Tokens t = tiktokAuth(verifier);
				OAuthLoopback.store(platform, t);
				return Publishers.get(platform).test();
			}
			case "twitch": {
				need(platform, "clientId", "Twitch Client ID from dev.twitch.tv");
				OAuthLoopback.Tokens t = OAuthLoopback.authorize(Endpoints.twitchAuth, Endpoints.twitchToken, Accounts.s(platform, "clientId"),
					Accounts.s(platform, "clientSecret"), "clips:edit user:edit:broadcast user:write:chat moderator:manage:announcements", null, null, true, false, 300);
				OAuthLoopback.store(platform, t);
				Accounts.set(platform, "userId", "");
				return Publishers.get(platform).test();
			}
			case "reddit": {
				need(platform, "clientId", "Reddit app client ID (installed app) from reddit.com/prefs/apps");
				OAuthLoopback.Tokens t = OAuthLoopback.authorize(Endpoints.redditAuth, Endpoints.redditToken, Accounts.s(platform, "clientId"), "",
					"identity submit", Map.of("duration", "permanent"), null, false, true, 300);
				OAuthLoopback.store(platform, t);
				return Publishers.get(platform).test();
			}
			case "bluesky":
			case "discord":
			case "webhook":
				Accounts.save();
				return Publishers.get(platform).test();
			default:
				throw new Exception("Unknown platform");
		}
	}

	/**
	 * TikTok Login Kit for desktop: PKCE with a hex-encoded SHA-256 challenge and client_key parameter.
	 */
	static OAuthLoopback.Tokens tiktokAuth(String verifier) throws Exception {
		com.sun.net.httpserver.HttpServer server = com.sun.net.httpserver.HttpServer.create(new java.net.InetSocketAddress("127.0.0.1", 0), 0);
		int port = server.getAddress().getPort();
		String redirect = "http://127.0.0.1:" + port + "/callback";
		String state = OAuthLoopback.randomString(16);
		java.util.concurrent.CompletableFuture<Map<String, String>> got = new java.util.concurrent.CompletableFuture<>();
		server.createContext("/callback", ex -> {
			Map<String, String> q = OAuthLoopback.query(ex.getRequestURI().getRawQuery());
			byte[] b = "<html><body style='background:#101016;color:#e8e8f0;font-family:sans-serif;text-align:center;padding-top:80px'><h2>TikTok connected! Go back to Minecraft.</h2></body></html>"
				.getBytes(java.nio.charset.StandardCharsets.UTF_8);
			ex.sendResponseHeaders(200, b.length);
			try (var o = ex.getResponseBody()) {
				o.write(b);
			}
			if (q.containsKey("code") || q.containsKey("error")) got.complete(q);
		});
		server.start();
		try {
			byte[] d = java.security.MessageDigest.getInstance("SHA-256").digest(verifier.getBytes(java.nio.charset.StandardCharsets.US_ASCII));
			StringBuilder hex = new StringBuilder();
			for (byte x : d) hex.append(String.format("%02x", x));
			String url = Endpoints.tiktokAuth + "?client_key=" + Json.enc(Accounts.s("tiktok", "clientId")) + "&response_type=code&scope="
				+ Json.enc("user.info.basic,video.publish") + "&redirect_uri=" + Json.enc(redirect) + "&state=" + state
				+ "&code_challenge=" + hex + "&code_challenge_method=S256";
			OAuthLoopback.browse(url);
			Map<String, String> q;
			try {
				q = got.get(300, java.util.concurrent.TimeUnit.SECONDS);
			} catch (Exception e) {
				throw new Exception("Timed out waiting for TikTok sign-in");
			}
			if (!q.containsKey("code")) throw new Exception("TikTok sign-in cancelled");
			Http.Resp r = Http.form(Endpoints.tiktokApi + "/v2/oauth/token/", null, Map.of("client_key", Accounts.s("tiktok", "clientId"),
				"client_secret", Accounts.s("tiktok", "clientSecret"), "code", q.get("code"), "grant_type", "authorization_code",
				"redirect_uri", redirect, "code_verifier", verifier));
			if (!r.ok()) throw new Exception("TikTok token: " + Json.errorText(r.status, r.body()));
			JsonObject o = Json.parse(r.body());
			OAuthLoopback.Tokens t = new OAuthLoopback.Tokens();
			t.accessToken = Json.str(o, "access_token", "");
			t.refreshToken = Json.str(o, "refresh_token", "");
			t.expiresAt = System.currentTimeMillis() + Json.num(o, "expires_in", 86400) * 1000L;
			if (t.accessToken.isBlank()) throw new Exception("TikTok token: " + Json.errorText(r.status, r.body()));
			return t;
		} finally {
			server.stop(0);
		}
	}

	static void need(String platform, String key, String what) throws Exception {
		if (Accounts.s(platform, key).isBlank()) throw new Exception("Enter your " + what + " first");
	}

	@SuppressWarnings("unused")
	private static JsonArray unused() {
		return new JsonArray();
	}
}
