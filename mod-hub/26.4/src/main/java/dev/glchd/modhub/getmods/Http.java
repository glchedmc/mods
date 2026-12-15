package dev.glchd.modhub.getmods;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.HexFormat;
import java.util.Map;
import net.fabricmc.loader.api.FabricLoader;

/** Tiny HTTP helper: every request carries a proper User-Agent, as Modrinth asks. */
public final class Http {
	private static final HttpClient CLIENT = HttpClient.newBuilder()
		.followRedirects(HttpClient.Redirect.NORMAL)
		.connectTimeout(Duration.ofSeconds(10))
		.build();
	public static final long MAX_DOWNLOAD = 200L * 1024 * 1024;

	private Http() {
	}

	public static String version() {
		return FabricLoader.getInstance().getModContainer("mod_hub").map(c -> c.getMetadata().getVersion().getFriendlyString()).orElse("dev");
	}

	public static String userAgent() {
		String v = version();
		int plus = v.indexOf('+');
		return "GLCHD/mod-hub/" + (plus > 0 ? v.substring(0, plus) : v) + " (modrinth.com/user/glched.mc)";
	}

	public static final class HttpError extends IOException {
		public final int status;
		public final String body;

		public HttpError(int status, String url, String body) {
			super("HTTP " + status + " from " + URI.create(url).getHost());
			this.status = status;
			this.body = body;
		}
	}

	private static HttpRequest.Builder req(String url, Map<String, String> headers) {
		HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(30)).header("User-Agent", userAgent());
		headers.forEach(b::header);
		return b;
	}

	public static String get(String url, Map<String, String> headers) throws IOException {
		return send(req(url, headers).GET().build());
	}

	public static String get(String url) throws IOException {
		return get(url, Map.of("Accept", "application/json"));
	}

	public static String postJson(String url, String json, Map<String, String> headers) throws IOException {
		HttpRequest.Builder b = req(url, headers).header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(json));
		return send(b.build());
	}

	private static String send(HttpRequest r) throws IOException {
		try {
			HttpResponse<String> resp = CLIENT.send(r, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
			if (resp.statusCode() / 100 != 2) {
				throw new HttpError(resp.statusCode(), r.uri().toString(), resp.body());
			}
			return resp.body();
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new IOException("interrupted", e);
		}
	}

	public static byte[] bytes(String url, long max) throws IOException {
		try {
			HttpResponse<InputStream> resp = CLIENT.send(req(url, Map.of()).GET().build(), HttpResponse.BodyHandlers.ofInputStream());
			try (InputStream in = resp.body()) {
				if (resp.statusCode() / 100 != 2) {
					throw new HttpError(resp.statusCode(), url, "");
				}
				byte[] data = in.readNBytes((int) Math.min(Integer.MAX_VALUE - 8, max + 1));
				if (data.length > max) {
					throw new IOException("too large");
				}
				return data;
			}
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new IOException("interrupted", e);
		}
	}

	/** Result of a streamed download. */
	public record Download(long size, String contentType, String finalUrl) {
	}

	/** Streams a URL into a file (a temp file inside the mods folder), refusing anything over MAX_DOWNLOAD. */
	public static Download download(String url, Path to) throws IOException {
		try {
			HttpResponse<InputStream> resp = CLIENT.send(req(url, Map.of()).GET().build(), HttpResponse.BodyHandlers.ofInputStream());
			try (InputStream in = resp.body()) {
				if (resp.statusCode() / 100 != 2) {
					throw new HttpError(resp.statusCode(), url, "");
				}
				long n = 0;
				byte[] buf = new byte[65536];
				try (OutputStream out = Files.newOutputStream(to)) {
					int r;
					while ((r = in.read(buf)) > 0) {
						n += r;
						if (n > MAX_DOWNLOAD) {
							throw new IOException("download is larger than 200 MB");
						}
						out.write(buf, 0, r);
					}
				}
				return new Download(n, resp.headers().firstValue("Content-Type").orElse(""), resp.uri().toString());
			}
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new IOException("interrupted", e);
		}
	}

	public static String hash(Path file, String algo) throws IOException {
		try {
			MessageDigest md = MessageDigest.getInstance(algo);
			try (InputStream in = Files.newInputStream(file)) {
				byte[] buf = new byte[65536];
				int r;
				while ((r = in.read(buf)) > 0) {
					md.update(buf, 0, r);
				}
			}
			return HexFormat.of().formatHex(md.digest());
		} catch (java.security.NoSuchAlgorithmException e) {
			throw new IOException(e);
		}
	}

	public static String enc(String s) {
		return java.net.URLEncoder.encode(s, StandardCharsets.UTF_8);
	}
}
