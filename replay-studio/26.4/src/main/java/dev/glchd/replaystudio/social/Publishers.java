package dev.glchd.replaystudio.social;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Official-API publishers for Discord, YouTube, X, Instagram, TikTok, Twitch, Bluesky, Reddit and custom webhooks. */
public final class Publishers {
	private Publishers() {
	}

	public static Publisher get(String id) {
		return switch (id) {
			case "discord" -> new Discord();
			case "youtube" -> new YouTube();
			case "x" -> new X();
			case "instagram" -> new Instagram();
			case "tiktok" -> new TikTok();
			case "twitch" -> new Twitch();
			case "bluesky" -> new Bluesky();
			case "reddit" -> new Reddit();
			case "webhook" -> new Webhook();
			default -> throw new IllegalArgumentException("Unknown platform " + id);
		};
	}

	static Map<String, String> bearer(String token) {
		Map<String, String> h = new LinkedHashMap<>();
		h.put("Authorization", "Bearer " + token);
		return h;
	}

	static void fail(String platform, Http.Resp r) throws Exception {
		if (!r.ok()) throw new Exception(platform + " " + Json.errorText(r.status, r.body()));
	}

	static String clip(String s, int max) {
		if (s == null) return "";
		return s.length() <= max ? s : s.substring(0, Math.max(0, max - 1)) + "…";
	}

	static String metaJson(Post p) {
		JsonObject o = new JsonObject();
		o.addProperty("kind", p.photo() ? "photo" : p.kind);
		o.addProperty("title", p.effectiveTitle());
		o.addProperty("caption", p.caption);
		o.addProperty("category", Categories.id(p.category));
		JsonArray tags = new JsonArray();
		p.tags.forEach(x -> tags.add(new com.google.gson.JsonPrimitive(x)));
		o.add("tags", tags);
		JsonArray hash = new JsonArray();
		Categories.hashtags(p.category).forEach(x -> hash.add(new com.google.gson.JsonPrimitive(x)));
		o.add("hashtags", hash);
		o.addProperty("pov", p.pov);
		o.addProperty("aspect", p.vertical ? "9:16" : "16:9");
		o.addProperty("filename", p.media.getFileName().toString());
		o.addProperty("source", "replay-studio");
		if (!p.musicTrack.isBlank()) o.addProperty("music", p.musicTrack);
		return Json.COMPACT.toJson(o);
	}

	// ================================================================== Discord

	public static final class Discord implements Publisher {
		public String id() {
			return "discord";
		}

		public static JsonObject payload(Post p) {
			JsonObject o = new JsonObject();
			String content = p.fullCaption();
			if (content.isBlank()) content = p.effectiveTitle();
			o.addProperty("content", clip(content, 2000));
			JsonObject e = new JsonObject();
			e.addProperty("title", clip(p.effectiveTitle(), 256));
			e.addProperty("color", 0x4F8CFF);
			JsonArray fields = new JsonArray();
			fields.add(field("Category", Categories.get(p.category).label, true));
			if (p.tags.size() != 0) fields.add(field("Tags", String.join(", ", p.tags), true));
			if (p.pov != null && !p.pov.isBlank()) fields.add(field("POV", p.pov, true));
			fields.add(field("Type", (p.photo() ? "Photo" : "Clip") + (p.vertical ? " • 9:16" : ""), true));
			if (!p.musicTrack.isBlank()) fields.add(field("Music", p.musicTrack, true));
			e.add("fields", fields);
			JsonObject footer = new JsonObject();
			footer.addProperty("text", "Replay and Clip Studio • GLCHD & Grok");
			e.add("footer", footer);
			if (p.photo()) {
				JsonObject img = new JsonObject();
				img.addProperty("url", "attachment://" + p.media.getFileName());
				e.add("image", img);
			}
			JsonArray embeds = new JsonArray();
			embeds.add(e);
			o.add("embeds", embeds);
			return o;
		}

		static JsonObject field(String n, String v, boolean inline) {
			JsonObject f = new JsonObject();
			f.addProperty("name", n);
			f.addProperty("value", clip(v, 1024));
			f.addProperty("inline", inline);
			return f;
		}

		public String publish(Post p, Status st) throws Exception {
			List<Accounts.DiscordChannel> all = Accounts.discordChannels();
			List<Accounts.DiscordChannel> targets = new ArrayList<>();
			int sel = p.discordChannel == -2 ? Accounts.discordSelected() : p.discordChannel;
			if (sel < 0 || sel >= all.size()) targets.addAll(all);
			else targets.add(all.get(sel));
			targets.removeIf(c -> !c.usable());
			if (targets.size() == 0) throw new Exception("Discord is not connected (add a webhook URL or bot token + channel ID)");
			byte[] data = Files.readAllBytes(p.media);
			if (data.length > 25L * 1024 * 1024) throw new Exception("File is larger than Discord's 25 MB upload limit");
			String payload = Json.COMPACT.toJson(payload(p));
			List<String> links = new ArrayList<>();
			int i = 0;
			for (Accounts.DiscordChannel c : targets) {
				st.update("Uploading to " + c.name, (double) i / targets.size());
				Http.Multipart mp = new Http.Multipart().field("payload_json", payload)
					.file("files[0]", p.media.getFileName().toString(), Http.mime(p.media), data);
				Http.Resp r;
				if (!c.webhookUrl.isBlank()) {
					String url = c.webhookUrl + (c.webhookUrl.contains("?") ? "&" : "?") + "wait=true";
					r = Http.multipart(url, null, mp, (s, t) -> st.update("Uploading to " + c.name, (s / (double) Math.max(1, t)) * 0.95));
				} else {
					r = Http.multipart(Endpoints.discord + "/channels/" + c.channelId + "/messages", Map.of("Authorization", "Bot " + c.botToken), mp,
						(s, t) -> st.update("Uploading to " + c.name, (s / (double) Math.max(1, t)) * 0.95));
				}
				fail("Discord", r);
				JsonObject o = Json.parse(r.body());
				String ch = Json.str(o, "channel_id", c.channelId);
				String guild = Json.str(o, "guild_id", "@me");
				String mid = Json.str(o, "id", "");
				links.add(mid.isBlank() ? c.name : "https://discord.com/channels/" + guild + "/" + ch + "/" + mid);
				i++;
			}
			return String.join(" ", links);
		}

		public String test() throws Exception {
			List<Accounts.DiscordChannel> all = Accounts.discordChannels();
			if (all.size() == 0) throw new Exception("No Discord webhook or bot channel saved");
			List<String> names = new ArrayList<>();
			for (Accounts.DiscordChannel c : all) {
				Http.Resp r;
				if (!c.webhookUrl.isBlank()) r = Http.get(c.webhookUrl, null);
				else r = Http.get(Endpoints.discord + "/channels/" + c.channelId, Map.of("Authorization", "Bot " + c.botToken));
				fail("Discord (" + c.name + ")", r);
				String n = Json.str(Json.parse(r.body()), "name", c.name);
				names.add(n);
			}
			return "OK: " + String.join(", ", names);
		}
	}

	// ================================================================== YouTube

	public static final class YouTube implements Publisher {
		public String id() {
			return "youtube";
		}

		public static boolean isShort(Post p) {
			return p.vertical && !p.photo() && (p.duration <= 0 || p.duration <= 180);
		}

		public static String metadata(Post p) {
			JsonObject root = new JsonObject();
			JsonObject sn = new JsonObject();
			String title = p.effectiveTitle();
			if (isShort(p) && !title.toLowerCase(Locale.ROOT).contains("#shorts")) title = clip(title, 92) + " #Shorts";
			sn.addProperty("title", clip(title.replace("<", "").replace(">", ""), 100));
			String desc = p.fullCaption();
			if (isShort(p) && !desc.toLowerCase(Locale.ROOT).contains("#shorts")) desc = desc + " #Shorts";
			sn.addProperty("description", clip(desc.replace("<", "").replace(">", ""), 5000));
			JsonArray tags = new JsonArray();
			tags.add(new com.google.gson.JsonPrimitive("minecraft"));
			for (String t : p.tags) if (!tags.toString().contains("\"" + t + "\"")) tags.add(new com.google.gson.JsonPrimitive(t));
			tags.add(new com.google.gson.JsonPrimitive(Categories.id(p.category)));
			if (isShort(p)) tags.add(new com.google.gson.JsonPrimitive("Shorts"));
			sn.add("tags", tags);
			sn.addProperty("categoryId", Integer.toString(Categories.youtubeId(p.category)));
			root.add("snippet", sn);
			JsonObject st = new JsonObject();
			String pv = p.privacy == null ? "public" : p.privacy.toLowerCase(Locale.ROOT);
			if (!pv.equals("unlisted") && !pv.equals("private")) pv = "public";
			st.addProperty("privacyStatus", pv);
			st.addProperty("selfDeclaredMadeForKids", false);
			root.add("status", st);
			return Json.COMPACT.toJson(root);
		}

		static String token() throws Exception {
			return OAuthLoopback.validToken("youtube", Endpoints.googleToken, false);
		}

		public String publish(Post p, Status st) throws Exception {
			if (p.photo()) throw new Exception("YouTube only accepts videos");
			String tok = token();
			byte[] data = Files.readAllBytes(p.media);
			st.update("Starting upload", 0.02);
			Map<String, String> h = bearer(tok);
			h.put("X-Upload-Content-Type", Http.mime(p.media));
			h.put("X-Upload-Content-Length", Long.toString(data.length));
			Http.Resp init = Http.json("POST", Endpoints.youtubeUpload + "/videos?uploadType=resumable&part=snippet,status", h, metadata(p));
			fail("YouTube", init);
			String loc = init.header("Location");
			if (loc == null) throw new Exception("YouTube did not return an upload URL");
			Map<String, String> uh = bearer(tok);
			uh.put("Content-Type", Http.mime(p.media));
			Http.Resp up = Http.bytes("PUT", loc, uh, data, (s, t) -> st.update("Uploading " + (int) (s * 100 / Math.max(1, t)) + "%", s / (double) Math.max(1, t)));
			fail("YouTube", up);
			String vid = Json.str(Json.parse(up.body()), "id", "");
			if (vid.isBlank()) throw new Exception("YouTube upload finished without a video id");
			return isShort(p) ? "https://youtube.com/shorts/" + vid : "https://youtu.be/" + vid;
		}

		public String test() throws Exception {
			Http.Resp r = Http.get(Endpoints.youtubeApi + "/channels?part=snippet&mine=true", bearer(token()));
			fail("YouTube", r);
			JsonArray items = Json.arr(Json.parse(r.body()), "items");
			if (items.size() == 0) return "OK: signed in (no channel on this account)";
			return "OK: " + Json.path(items.get(0).getAsJsonObject(), "snippet", "title");
		}
	}

	// ================================================================== X (Twitter)

	public static final class X implements Publisher {
		public String id() {
			return "x";
		}

		static boolean oauth1() {
			return !Accounts.s("x", "apiKey").isBlank() && !Accounts.s("x", "accessTokenSecret").isBlank();
		}

		static Map<String, String> auth(String method, String url, Map<String, String> signedParams) throws Exception {
			if (oauth1()) {
				return Map.of("Authorization", OAuth1.header(method, url, signedParams, Accounts.s("x", "apiKey"), Accounts.s("x", "apiSecret"),
					Accounts.s("x", "accessToken"), Accounts.s("x", "accessTokenSecret")));
			}
			return bearer(OAuthLoopback.validToken("x", Endpoints.xToken, !Accounts.s("x", "clientSecret").isBlank()));
		}

		public static JsonObject tweet(Post p, String mediaId) {
			JsonObject o = new JsonObject();
			o.addProperty("text", clip(p.fullCaption().isBlank() ? p.effectiveTitle() : p.fullCaption(), 280));
			if (mediaId != null && !mediaId.isBlank()) {
				JsonObject m = new JsonObject();
				JsonArray ids = new JsonArray();
				ids.add(new com.google.gson.JsonPrimitive(mediaId));
				m.add("media_ids", ids);
				o.add("media", m);
			}
			return o;
		}

		public String publish(Post p, Status st) throws Exception {
			byte[] data = Files.readAllBytes(p.media);
			boolean image = p.photo();
			String mediaType = Http.mime(p.media);
			String category = image ? "tweet_image" : "tweet_video";
			String base = Endpoints.xUpload;
			st.update("Uploading 0%", 0.01);
			Map<String, String> initP = new LinkedHashMap<>();
			initP.put("command", "INIT");
			initP.put("media_type", mediaType);
			initP.put("total_bytes", Long.toString(data.length));
			initP.put("media_category", category);
			Http.Resp init = Http.form(base, auth("POST", base, initP), initP);
			fail("X upload INIT", init);
			JsonObject io = Json.parse(init.body());
			String mediaId = Json.str(io, "media_id_string", Json.str(io, "media_id", ""));
			if (mediaId.isBlank()) throw new Exception("X upload INIT returned no media id");
			int chunk = 4 * 1024 * 1024;
			int seg = 0;
			for (int off = 0; off < data.length; off += chunk, seg++) {
				byte[] part = Arrays.copyOfRange(data, off, Math.min(data.length, off + chunk));
				Http.Multipart mp = new Http.Multipart().field("command", "APPEND").field("media_id", mediaId)
					.field("segment_index", Integer.toString(seg)).file("media", "chunk", "application/octet-stream", part);
				final int done = off;
				Http.Resp ap = Http.multipart(base, auth("POST", base, null), mp, (s, t) -> {
					double f = (done + s) / (double) data.length;
					st.update("Uploading " + (int) (f * 100) + "%", f * 0.9);
				});
				fail("X upload APPEND", ap);
			}
			Map<String, String> finP = new LinkedHashMap<>();
			finP.put("command", "FINALIZE");
			finP.put("media_id", mediaId);
			Http.Resp fin = Http.form(base, auth("POST", base, finP), finP);
			fail("X upload FINALIZE", fin);
			JsonObject fo = Json.parse(fin.body());
			for (int tries = 0; fo.has("processing_info") && tries < 120; tries++) {
				String state = Json.path(fo, "processing_info", "state");
				if (state.equals("succeeded")) break;
				if (state.equals("failed")) throw new Exception("X could not process the video: " + Json.path(fo, "processing_info", "error", "message"));
				st.update("Processing on X", 0.92);
				long wait = Math.max(1, Json.num(fo.getAsJsonObject("processing_info"), "check_after_secs", 2));
				Thread.sleep(wait * 1000);
				String su = base + "?command=STATUS&media_id=" + mediaId;
				Map<String, String> sp = new LinkedHashMap<>();
				sp.put("command", "STATUS");
				sp.put("media_id", mediaId);
				Http.Resp sr = Http.get(su, auth("GET", su, sp));
				fail("X upload STATUS", sr);
				fo = Json.parse(sr.body());
			}
			st.update("Posting", 0.96);
			String tu = Endpoints.xApi + "/tweets";
			Http.Resp tr = Http.json("POST", tu, auth("POST", tu, null), Json.COMPACT.toJson(tweet(p, mediaId)));
			fail("X", tr);
			String id = Json.path(Json.parse(tr.body()), "data", "id");
			return id.isBlank() ? "Posted to X" : "https://x.com/i/status/" + id;
		}

		public String test() throws Exception {
			String u = Endpoints.xApi + "/users/me";
			Http.Resp r = Http.get(u, auth("GET", u, null));
			fail("X", r);
			return "OK: @" + Json.path(Json.parse(r.body()), "data", "username");
		}
	}

	// ================================================================== Instagram

	public static final class Instagram implements Publisher {
		public String id() {
			return "instagram";
		}

		static String graph() {
			return Accounts.s("instagram", "loginType").equals("instagram") ? Endpoints.instagramGraph : Endpoints.metaGraph;
		}

		public static Map<String, String> containerParams(Post p, String url) {
			Map<String, String> f = new LinkedHashMap<>();
			String cap = p.fullCaption();
			if (!p.title.isBlank() && !cap.startsWith(p.title)) cap = p.title + "\n" + cap;
			f.put("caption", clip(cap, 2200));
			if (p.photo()) {
				f.put("image_url", url);
			} else {
				f.put("media_type", "REELS");
				f.put("video_url", url);
				f.put("share_to_feed", "true");
			}
			return f;
		}

		public String publish(Post p, Status st) throws Exception {
			String tok = Accounts.s("instagram", "accessToken");
			String ig = Accounts.s("instagram", "igUserId");
			if (tok.isBlank() || ig.isBlank()) throw new Exception("Instagram is not connected");
			st.update("Uploading to media host", 0.05);
			String url = MediaHost.upload(p.media);
			st.update("Creating " + (p.photo() ? "photo" : "Reel"), 0.3);
			Map<String, String> f = containerParams(p, url);
			f.put("access_token", tok);
			Http.Resp c = Http.form(graph() + "/" + ig + "/media", null, f);
			fail("Instagram", c);
			String cid = Json.str(Json.parse(c.body()), "id", "");
			if (cid.isBlank()) throw new Exception("Instagram returned no container id");
			if (!p.photo()) {
				for (int i = 0; i < 150; i++) {
					Http.Resp s = Http.get(graph() + "/" + cid + "?fields=status_code,status&access_token=" + Json.enc(tok), null);
					fail("Instagram status", s);
					String code = Json.str(Json.parse(s.body()), "status_code", "");
					if (code.equals("FINISHED")) break;
					if (code.equals("ERROR") || code.equals("EXPIRED")) throw new Exception("Instagram processing " + code + ": " + Json.str(Json.parse(s.body()), "status", ""));
					st.update("Processing on Instagram", 0.3 + Math.min(0.6, i * 0.02));
					Thread.sleep(4000);
					if (i == 149) throw new Exception("Instagram processing timed out");
				}
			}
			st.update("Publishing", 0.95);
			Http.Resp pub = Http.form(graph() + "/" + ig + "/media_publish", null, Map.of("creation_id", cid, "access_token", tok));
			fail("Instagram publish", pub);
			String mid = Json.str(Json.parse(pub.body()), "id", "");
			Http.Resp link = Http.get(graph() + "/" + mid + "?fields=permalink&access_token=" + Json.enc(tok), null);
			String perma = link.ok() ? Json.str(Json.parse(link.body()), "permalink", "") : "";
			return perma.isBlank() ? "Posted to Instagram" : perma;
		}

		public String test() throws Exception {
			String tok = Accounts.s("instagram", "accessToken");
			String ig = Accounts.s("instagram", "igUserId");
			if (tok.isBlank() || ig.isBlank()) throw new Exception("Instagram is not connected");
			Http.Resp r = Http.get(graph() + "/" + ig + "?fields=username&access_token=" + Json.enc(tok), null);
			fail("Instagram", r);
			return "OK: @" + Json.str(Json.parse(r.body()), "username", ig);
		}
	}

	// ================================================================== TikTok

	public static final class TikTok implements Publisher {
		public String id() {
			return "tiktok";
		}

		public static String videoInit(Post p, long size, long chunk, int chunks) {
			JsonObject root = new JsonObject();
			JsonObject pi = new JsonObject();
			pi.addProperty("title", clip(p.fullCaption().isBlank() ? p.effectiveTitle() : p.fullCaption(), 2200));
			pi.addProperty("privacy_level", tiktokPrivacy(p.privacy));
			pi.addProperty("disable_duet", false);
			pi.addProperty("disable_comment", false);
			pi.addProperty("disable_stitch", false);
			root.add("post_info", pi);
			JsonObject si = new JsonObject();
			si.addProperty("source", "FILE_UPLOAD");
			si.addProperty("video_size", size);
			si.addProperty("chunk_size", chunk);
			si.addProperty("total_chunk_count", chunks);
			root.add("source_info", si);
			return Json.COMPACT.toJson(root);
		}

		public static String photoInit(Post p, String url) {
			JsonObject root = new JsonObject();
			JsonObject pi = new JsonObject();
			pi.addProperty("title", clip(p.effectiveTitle(), 90));
			pi.addProperty("description", clip(p.fullCaption(), 4000));
			pi.addProperty("privacy_level", tiktokPrivacy(p.privacy));
			root.add("post_info", pi);
			JsonObject si = new JsonObject();
			si.addProperty("source", "PULL_FROM_URL");
			JsonArray imgs = new JsonArray();
			imgs.add(new com.google.gson.JsonPrimitive(url));
			si.add("photo_images", imgs);
			si.addProperty("photo_cover_index", 0);
			root.add("source_info", si);
			root.addProperty("post_mode", "DIRECT_POST");
			root.addProperty("media_type", "PHOTO");
			return Json.COMPACT.toJson(root);
		}

		static String tiktokPrivacy(String p) {
			String v = p == null ? "" : p.toLowerCase(Locale.ROOT);
			if (v.equals("private")) return "SELF_ONLY";
			if (v.equals("unlisted")) return "MUTUAL_FOLLOW_FRIENDS";
			return "PUBLIC_TO_EVERYONE";
		}

		static String token() throws Exception {
			return OAuthLoopback.validToken("tiktok", Endpoints.tiktokApi + "/v2/oauth/token/", false);
		}

		public String publish(Post p, Status st) throws Exception {
			String tok = token();
			if (p.photo()) {
				st.update("Uploading to media host", 0.1);
				String url = MediaHost.upload(p.media);
				Http.Resp r = Http.json("POST", Endpoints.tiktokApi + "/v2/post/publish/content/init/", bearer(tok), photoInit(p, url));
				fail("TikTok", r);
				checkErr(r.body());
				return "Posted photo to TikTok (" + Json.path(Json.parse(r.body()), "data", "publish_id") + ")";
			}
			long size = Files.size(p.media);
			long chunk = size;
			int chunks = 1;
			if (size > 64L * 1024 * 1024) {
				chunk = 32L * 1024 * 1024;
				chunks = (int) (size / chunk); // last chunk absorbs the remainder
			}
			st.update("Starting upload", 0.02);
			Http.Resp init = Http.json("POST", Endpoints.tiktokApi + "/v2/post/publish/video/init/", bearer(tok), videoInit(p, size, chunks == 1 ? size : chunk, chunks));
			fail("TikTok", init);
			checkErr(init.body());
			JsonObject d = Json.parse(init.body()).getAsJsonObject("data");
			String uploadUrl = Json.str(d, "upload_url", "");
			String publishId = Json.str(d, "publish_id", "");
			if (uploadUrl.isBlank()) throw new Exception("TikTok returned no upload URL");
			byte[] data = Files.readAllBytes(p.media);
			long off = 0;
			for (int i = 0; i < chunks; i++) {
				long end = i == chunks - 1 ? size : off + chunk;
				byte[] part = Arrays.copyOfRange(data, (int) off, (int) end);
				Map<String, String> h = new LinkedHashMap<>();
				h.put("Content-Type", Http.mime(p.media));
				h.put("Content-Range", "bytes " + off + "-" + (end - 1) + "/" + size);
				final long base = off;
				Http.Resp up = Http.bytes("PUT", uploadUrl, h, part, (s, t) -> {
					double f = (base + s) / (double) size;
					st.update("Uploading " + (int) (f * 100) + "%", f * 0.95);
				});
				fail("TikTok upload", up);
				off = end;
			}
			st.update("Processing on TikTok", 0.97);
			return "Posted to TikTok (" + publishId + ")";
		}

		static void checkErr(String body) throws Exception {
			String code = Json.path(Json.parse(body), "error", "code");
			if (!code.isBlank() && !code.equals("ok")) throw new Exception("TikTok: " + code + " " + Json.path(Json.parse(body), "error", "message"));
		}

		public String test() throws Exception {
			Http.Resp r = Http.get(Endpoints.tiktokApi + "/v2/user/info/?fields=display_name", bearer(token()));
			fail("TikTok", r);
			return "OK: " + Json.path(Json.parse(r.body()), "data", "user", "display_name");
		}
	}

	// ================================================================== Twitch

	public static final class Twitch implements Publisher {
		public String id() {
			return "twitch";
		}

		static Map<String, String> helix() throws Exception {
			Map<String, String> h = bearer(OAuthLoopback.validToken("twitch", Endpoints.twitchToken, false));
			h.put("Client-Id", Accounts.s("twitch", "clientId"));
			return h;
		}

		static String userId(Map<String, String> h) throws Exception {
			String id = Accounts.s("twitch", "userId");
			if (!id.isBlank()) return id;
			Http.Resp r = Http.get(Endpoints.twitchApi + "/users", h);
			fail("Twitch", r);
			JsonArray d = Json.arr(Json.parse(r.body()), "data");
			if (d.size() == 0) throw new Exception("Twitch: could not look up your user id");
			id = Json.str(d.get(0).getAsJsonObject(), "id", "");
			Accounts.set("twitch", "userId", id);
			Accounts.set("twitch", "login", Json.str(d.get(0).getAsJsonObject(), "login", ""));
			Accounts.save();
			return id;
		}

		public static JsonObject chatMessage(String broadcaster, String sender, String text) {
			JsonObject o = new JsonObject();
			o.addProperty("broadcaster_id", broadcaster);
			o.addProperty("sender_id", sender);
			o.addProperty("message", clip(text, 500));
			return o;
		}

		public String publish(Post p, Status st) throws Exception {
			Map<String, String> h = helix();
			String uid = userId(h);
			String link = "";
			String note = "";
			if (!p.photo()) {
				st.update("Creating Twitch clip", 0.2);
				Http.Resp c = Http.send("POST", Endpoints.twitchApi + "/clips?broadcaster_id=" + uid, h, null);
				if (c.ok()) {
					JsonArray d = Json.arr(Json.parse(c.body()), "data");
					if (d.size() != 0) {
						link = "https://clips.twitch.tv/" + Json.str(d.get(0).getAsJsonObject(), "id", "");
						note = "clip";
					}
				} else {
					note = "clip unavailable (" + Json.errorText(c.status, c.body()) + ")";
				}
			}
			if (link.isBlank()) {
				JsonObject m = new JsonObject();
				m.addProperty("user_id", uid);
				m.addProperty("description", clip(p.effectiveTitle(), 140));
				Http.Resp mr = Http.json("POST", Endpoints.twitchApi + "/streams/markers", h, Json.COMPACT.toJson(m));
				if (mr.ok()) note += (note.isBlank() ? "" : ", ") + "stream marker created";
			}
			st.update("Posting to Twitch chat", 0.7);
			String text = (p.photo() ? "New photo: " : "New clip: ") + p.fullCaption() + (link.isBlank() ? "" : " " + link);
			Http.Resp chat = Http.json("POST", Endpoints.twitchApi + "/chat/messages", h, Json.COMPACT.toJson(chatMessage(uid, uid, text)));
			boolean sent = chat.ok() && Json.arr(Json.parse(chat.body()), "data").size() != 0
				&& Json.bool(Json.arr(Json.parse(chat.body()), "data").get(0).getAsJsonObject(), "is_sent", true);
			if (!sent) {
				Http.Resp ann = Http.json("POST", Endpoints.twitchApi + "/chat/announcements?broadcaster_id=" + uid + "&moderator_id=" + uid, h,
					Json.COMPACT.toJson(Map.of("message", clip(text, 500))));
				sent = ann.ok();
			}
			if (!sent && link.isBlank()) throw new Exception("Twitch: " + Json.errorText(chat.status, chat.body()) + (note.isBlank() ? "" : " (" + note + ")"));
			String login = Accounts.s("twitch", "login");
			return (link.isBlank() ? "https://twitch.tv/" + login : link) + (note.isBlank() || note.equals("clip") ? "" : " [" + note + "]");
		}

		public String test() throws Exception {
			Map<String, String> h = helix();
			Accounts.set("twitch", "userId", "");
			String id = userId(h);
			return "OK: " + Accounts.s("twitch", "login") + " (" + id + ")";
		}
	}

	// ================================================================== Bluesky

	public static final class Bluesky implements Publisher {
		public String id() {
			return "bluesky";
		}

		static String host() {
			String h = Accounts.s("bluesky", "service");
			return h.isBlank() ? Endpoints.bluesky : h.replaceAll("/$", "");
		}

		record Session(String jwt, String did, String handle) {
		}

		static Session login() throws Exception {
			String handle = Accounts.s("bluesky", "handle");
			String pw = Accounts.s("bluesky", "appPassword");
			if (handle.isBlank() || pw.isBlank()) throw new Exception("Bluesky: enter your handle and an app password");
			JsonObject body = new JsonObject();
			body.addProperty("identifier", handle.replaceFirst("^@", ""));
			body.addProperty("password", pw);
			Http.Resp r = Http.json("POST", host() + "/xrpc/com.atproto.server.createSession", null, Json.COMPACT.toJson(body));
			fail("Bluesky login", r);
			JsonObject o = Json.parse(r.body());
			return new Session(Json.str(o, "accessJwt", ""), Json.str(o, "did", ""), Json.str(o, "handle", handle));
		}

		public static JsonObject record(Post p, JsonObject blob, boolean image) {
			JsonObject rec = new JsonObject();
			rec.addProperty("$type", "app.bsky.feed.post");
			String text = p.fullCaption().isBlank() ? p.effectiveTitle() : p.fullCaption();
			// Bluesky counts graphemes; keep well under 300
			rec.addProperty("text", clip(text, 300));
			rec.addProperty("createdAt", Instant.now().truncatedTo(ChronoUnit.MILLIS).toString());
			JsonArray facets = new JsonArray();
			byte[] utf8 = rec.get("text").getAsString().getBytes(java.nio.charset.StandardCharsets.UTF_8);
			String s = rec.get("text").getAsString();
			java.util.regex.Matcher m = java.util.regex.Pattern.compile("(^|\\s)(#[\\p{L}0-9_]+)").matcher(s);
			while (m.find()) {
				int start = m.start(2), end = m.end(2);
				JsonObject f = new JsonObject();
				JsonObject idx = new JsonObject();
				idx.addProperty("byteStart", s.substring(0, start).getBytes(java.nio.charset.StandardCharsets.UTF_8).length);
				idx.addProperty("byteEnd", s.substring(0, end).getBytes(java.nio.charset.StandardCharsets.UTF_8).length);
				f.add("index", idx);
				JsonArray feats = new JsonArray();
				JsonObject ft = new JsonObject();
				ft.addProperty("$type", "app.bsky.richtext.facet#tag");
				ft.addProperty("tag", s.substring(start + 1, end));
				feats.add(ft);
				f.add("features", feats);
				facets.add(f);
			}
			if (utf8.length > 0 && facets.size() != 0) rec.add("facets", facets);
			if (blob != null) {
				JsonObject embed = new JsonObject();
				if (image) {
					embed.addProperty("$type", "app.bsky.embed.images");
					JsonArray imgs = new JsonArray();
					JsonObject im = new JsonObject();
					im.add("image", blob);
					im.addProperty("alt", clip(p.caption.isBlank() ? p.effectiveTitle() : p.caption, 1000));
					imgs.add(im);
					embed.add("images", imgs);
				} else {
					embed.addProperty("$type", "app.bsky.embed.video");
					embed.add("video", blob);
					if (p.vertical) {
						JsonObject ar = new JsonObject();
						ar.addProperty("width", 9);
						ar.addProperty("height", 16);
						embed.add("aspectRatio", ar);
					}
				}
				rec.add("embed", embed);
			}
			return rec;
		}

		public String publish(Post p, Status st) throws Exception {
			st.update("Signing in to Bluesky", 0.05);
			Session s = login();
			byte[] data = Files.readAllBytes(p.media);
			boolean image = p.photo();
			if (image && data.length > 1_000_000) throw new Exception("Bluesky images must be under 1 MB (save as JPG or smaller)");
			if (!image && data.length > 100L * 1024 * 1024) throw new Exception("Bluesky videos must be under 100 MB");
			st.update("Uploading 0%", 0.1);
			Map<String, String> h = bearer(s.jwt);
			h.put("Content-Type", Http.mime(p.media));
			Http.Resp up = Http.bytes("POST", host() + "/xrpc/com.atproto.repo.uploadBlob", h, data, (a, t) -> {
				double f = a / (double) Math.max(1, t);
				st.update("Uploading " + (int) (f * 100) + "%", 0.1 + f * 0.8);
			});
			fail("Bluesky upload", up);
			JsonObject blob = Json.parse(up.body()).getAsJsonObject("blob");
			JsonObject body = new JsonObject();
			body.addProperty("repo", s.did);
			body.addProperty("collection", "app.bsky.feed.post");
			body.add("record", record(p, blob, image));
			st.update("Posting", 0.95);
			Http.Resp r = Http.json("POST", host() + "/xrpc/com.atproto.repo.createRecord", bearer(s.jwt), Json.COMPACT.toJson(body));
			fail("Bluesky", r);
			String uri = Json.str(Json.parse(r.body()), "uri", "");
			String rkey = uri.substring(uri.lastIndexOf('/') + 1);
			return uri.isBlank() ? "Posted to Bluesky" : "https://bsky.app/profile/" + s.handle + "/post/" + rkey;
		}

		public String test() throws Exception {
			Session s = login();
			return "OK: @" + s.handle;
		}
	}

	// ================================================================== Reddit

	public static final class Reddit implements Publisher {
		public String id() {
			return "reddit";
		}

		static final String UA = "ReplayClipStudio/1.4.1 (by GLCHD and Grok)";

		static Map<String, String> auth() throws Exception {
			Map<String, String> h = bearer(OAuthLoopback.validToken("reddit", Endpoints.redditToken, true));
			h.put("User-Agent", UA);
			return h;
		}

		public static Map<String, String> submitForm(Post p, String sr, String mediaUrl) {
			Map<String, String> f = new LinkedHashMap<>();
			f.put("sr", sr.replaceFirst("^/?r/", ""));
			f.put("title", clip(p.effectiveTitle(), 300));
			f.put("api_type", "json");
			f.put("resubmit", "true");
			if (mediaUrl != null && !mediaUrl.isBlank()) {
				f.put("kind", p.photo() ? "image" : "video");
				f.put("url", mediaUrl);
			} else {
				f.put("kind", "self");
				f.put("text", p.fullCaption());
			}
			String flair = Categories.get(p.category).label;
			f.put("flair_text", flair);
			return f;
		}

		public String publish(Post p, Status st) throws Exception {
			String sr = p.subreddit.isBlank() ? Accounts.s("reddit", "subreddit") : p.subreddit;
			if (sr.isBlank()) throw new Exception("Reddit: choose a subreddit");
			String mediaUrl = "";
			if (MediaHost.configured()) {
				st.update("Uploading to media host", 0.1);
				mediaUrl = MediaHost.upload(p.media);
			}
			st.update("Submitting to r/" + sr, 0.6);
			Http.Resp r = Http.form(Endpoints.redditApi + "/api/submit", auth(), submitForm(p, sr, mediaUrl));
			fail("Reddit", r);
			JsonObject j = Json.parse(r.body()).has("json") ? Json.parse(r.body()).getAsJsonObject("json") : new JsonObject();
			JsonArray errs = Json.arr(j, "errors");
			if (errs.size() != 0) throw new Exception("Reddit: " + errs.get(0).toString());
			String url = Json.path(j, "data", "url");
			return url.isBlank() ? "Posted to r/" + sr : url;
		}

		public String test() throws Exception {
			Http.Resp r = Http.get(Endpoints.redditApi + "/api/v1/me", auth());
			fail("Reddit", r);
			return "OK: u/" + Json.str(Json.parse(r.body()), "name", "?");
		}
	}

	// ================================================================== Custom webhook

	public static final class Webhook implements Publisher {
		public String id() {
			return "webhook";
		}

		public String publish(Post p, Status st) throws Exception {
			String url = Accounts.s("webhook", "url");
			if (url.isBlank()) throw new Exception("Custom webhook URL is not set");
			Map<String, String> h = new LinkedHashMap<>();
			String tok = Accounts.s("webhook", "token");
			if (!tok.isBlank()) h.put("Authorization", "Bearer " + tok);
			String extra = Accounts.s("webhook", "headers");
			for (String line : extra.split("\\n")) {
				int i = line.indexOf(':');
				if (i > 0) h.put(line.substring(0, i).trim(), line.substring(i + 1).trim());
			}
			byte[] data = Files.readAllBytes(p.media);
			st.update("Uploading 0%", 0.01);
			Http.Resp r;
			if (Accounts.s("webhook", "format").equals("json")) {
				JsonObject o = Json.parse(metaJson(p));
				o.addProperty("mimeType", Http.mime(p.media));
				o.addProperty("fileBase64", Base64.getEncoder().encodeToString(data));
				r = Http.json("POST", url, h, Json.COMPACT.toJson(o));
			} else {
				Http.Multipart mp = new Http.Multipart().file("file", p.media.getFileName().toString(), Http.mime(p.media), data)
					.field("metadata", metaJson(p)).field("title", p.effectiveTitle()).field("caption", p.fullCaption())
					.field("category", Categories.id(p.category));
				r = Http.multipart(url, h, mp, (s, t) -> {
					double f = s / (double) Math.max(1, t);
					st.update("Uploading " + (int) (f * 100) + "%", f);
				});
			}
			fail("Webhook", r);
			String body = r.body().trim();
			if (body.startsWith("http")) return body;
			JsonObject o = Json.parse(body);
			for (String k : new String[] {"url", "link", "postUrl", "permalink"}) {
				String v = Json.str(o, k, "");
				if (!v.isBlank()) return v;
			}
			return "Sent to webhook (HTTP " + r.status + ")";
		}

		public String test() throws Exception {
			String url = Accounts.s("webhook", "url");
			if (url.isBlank()) throw new Exception("Custom webhook URL is not set");
			return "OK: " + url;
		}
	}
}
