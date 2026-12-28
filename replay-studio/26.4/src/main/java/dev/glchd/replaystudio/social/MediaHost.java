package dev.glchd.replaystudio.social;

import com.google.gson.JsonObject;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Turns a local file into a public HTTPS URL, which Instagram (and TikTok photo posts) require.
 * Configured in the shared accounts file under "mediahost": mode = imgur | custom | put, plus url / token / clientId.
 */
public final class MediaHost {
	private MediaHost() {
	}

	public static boolean configured() {
		return !Accounts.s("mediahost", "mode").isBlank();
	}

	public static String upload(Path file) throws Exception {
		String mode = Accounts.s("mediahost", "mode").toLowerCase();
		byte[] data = Files.readAllBytes(file);
		String name = file.getFileName().toString();
		switch (mode) {
			case "imgur": {
				String cid = Accounts.s("mediahost", "clientId");
				if (cid.isBlank()) throw new Exception("Media host: Imgur client ID missing");
				Http.Multipart mp = new Http.Multipart().field("type", "file").file("video", name, Http.mime(file), data);
				if (Http.isImage(file)) mp = new Http.Multipart().field("type", "file").file("image", name, Http.mime(file), data);
				Http.Resp r = Http.multipart(Endpoints.imgur + "/upload", Map.of("Authorization", "Client-ID " + cid), mp, null);
				if (!r.ok()) throw new Exception("Imgur upload failed: " + Json.errorText(r.status, r.body()));
				String link = Json.path(Json.parse(r.body()), "data", "link");
				if (link.isBlank()) throw new Exception("Imgur returned no link");
				return link;
			}
			case "put": {
				// Presigned S3/R2 PUT URL. {name} is replaced by the file name. publicBase is the public URL prefix.
				String url = Accounts.s("mediahost", "url").replace("{name}", Json.enc(name));
				if (url.isBlank()) throw new Exception("Media host: presigned URL missing");
				Http.Resp r = Http.bytes("PUT", url, Map.of("Content-Type", Http.mime(file)), data, null);
				if (!r.ok()) throw new Exception("Presigned upload failed: " + Json.errorText(r.status, r.body()));
				String base = Accounts.s("mediahost", "publicBase");
				if (!base.isBlank()) return base.replaceAll("/$", "") + "/" + Json.enc(name);
				int q = url.indexOf('?');
				return q > 0 ? url.substring(0, q) : url;
			}
			case "custom": {
				String url = Accounts.s("mediahost", "url");
				if (url.isBlank()) throw new Exception("Media host: upload URL missing");
				Map<String, String> h = new LinkedHashMap<>();
				String tok = Accounts.s("mediahost", "token");
				if (!tok.isBlank()) h.put("Authorization", "Bearer " + tok);
				Http.Multipart mp = new Http.Multipart().file("file", name, Http.mime(file), data).field("filename", name);
				Http.Resp r = Http.multipart(url, h, mp, null);
				if (!r.ok()) throw new Exception("Media host upload failed: " + Json.errorText(r.status, r.body()));
				String body = r.body().trim();
				if (body.startsWith("http")) return body;
				JsonObject o = Json.parse(body);
				for (String k : new String[] {"url", "link", "publicUrl", "public_url"}) {
					String v = Json.str(o, k, "");
					if (v.startsWith("http")) return v;
				}
				String d = Json.path(o, "data", "url");
				if (d.startsWith("http")) return d;
				String dl = Json.path(o, "data", "link");
				if (dl.startsWith("http")) return dl;
				throw new Exception("Media host response had no URL");
			}
			default:
				throw new Exception("Instagram needs a public media URL: set up a Media Host (Imgur, presigned S3/R2 or custom upload) in Connected Accounts");
		}
	}

	static String b64(byte[] b) {
		return Base64.getEncoder().encodeToString(b);
	}
}
