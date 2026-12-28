package dev.glchd.replaystudio.social;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Flow;

/** java.net.http wrapper: JSON, form, raw and multipart requests with upload progress. No external dependencies. */
public final class Http {
	public interface Progress {
		void onProgress(long sent, long total);
	}

	public static final class Resp {
		public final int status;
		public final byte[] bytes;
		public final Map<String, List<String>> headers;

		Resp(int status, byte[] bytes, Map<String, List<String>> headers) {
			this.status = status;
			this.bytes = bytes;
			this.headers = headers;
		}

		public String body() {
			return new String(bytes, StandardCharsets.UTF_8);
		}

		public boolean ok() {
			return status >= 200 && status < 300;
		}

		public String header(String name) {
			for (Map.Entry<String, List<String>> e : headers.entrySet()) {
				if (e.getKey() != null && e.getKey().equalsIgnoreCase(name) && !e.getValue().isEmpty()) return e.getValue().get(0);
			}
			return null;
		}
	}

	private static volatile HttpClient client;

	private Http() {
	}

	public static HttpClient client() {
		HttpClient c = client;
		if (c == null) {
			synchronized (Http.class) {
				if (client == null) client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(20)).followRedirects(HttpClient.Redirect.NORMAL).build();
				c = client;
			}
		}
		return c;
	}

	public static Resp send(String method, String url, Map<String, String> headers, HttpRequest.BodyPublisher body) throws IOException {
		try {
			HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofMinutes(30));
			if (headers != null) headers.forEach((k, v) -> {
				if (v != null) b.header(k, v);
			});
			b.method(method, body == null ? HttpRequest.BodyPublishers.noBody() : body);
			HttpResponse<byte[]> r = client().send(b.build(), HttpResponse.BodyHandlers.ofByteArray());
			return new Resp(r.statusCode(), r.body(), r.headers().map());
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new IOException("interrupted");
		} catch (IllegalArgumentException e) {
			throw new IOException("Bad URL: " + url);
		}
	}

	public static Resp get(String url, Map<String, String> headers) throws IOException {
		return send("GET", url, headers, null);
	}

	public static Resp json(String method, String url, Map<String, String> headers, String json) throws IOException {
		Map<String, String> h = new LinkedHashMap<>();
		if (headers != null) h.putAll(headers);
		h.putIfAbsent("Content-Type", "application/json; charset=utf-8");
		return send(method, url, h, HttpRequest.BodyPublishers.ofString(json, StandardCharsets.UTF_8));
	}

	public static Resp form(String url, Map<String, String> headers, Map<String, String> fields) throws IOException {
		Map<String, String> h = new LinkedHashMap<>();
		if (headers != null) h.putAll(headers);
		h.put("Content-Type", "application/x-www-form-urlencoded");
		return send("POST", url, h, HttpRequest.BodyPublishers.ofString(formEncode(fields), StandardCharsets.UTF_8));
	}

	public static String formEncode(Map<String, String> fields) {
		StringBuilder b = new StringBuilder();
		for (Map.Entry<String, String> e : fields.entrySet()) {
			if (b.length() > 0) b.append('&');
			b.append(Json.enc(e.getKey())).append('=').append(Json.enc(e.getValue()));
		}
		return b.toString();
	}

	public static Resp bytes(String method, String url, Map<String, String> headers, byte[] data, Progress p) throws IOException {
		return send(method, url, headers, progressBody(data, p));
	}

	static HttpRequest.BodyPublisher progressBody(byte[] data, Progress p) {
		if (p == null) return HttpRequest.BodyPublishers.ofByteArray(data);
		return HttpRequest.BodyPublishers.fromPublisher(subscriber -> subscriber.onSubscribe(new Flow.Subscription() {
			int pos;
			boolean done;

			@Override
			public synchronized void request(long n) {
				if (done) return;
				for (long i = 0; i < n && !done; i++) {
					if (pos >= data.length) {
						done = true;
						p.onProgress(data.length, data.length);
						subscriber.onComplete();
						return;
					}
					int len = Math.min(256 * 1024, data.length - pos);
					ByteBuffer chunk = ByteBuffer.wrap(data, pos, len).asReadOnlyBuffer();
					pos += len; // advance before onNext: the subscriber may re-enter request()
					subscriber.onNext(chunk);
					p.onProgress(pos, data.length);
				}
			}

			@Override
			public synchronized void cancel() {
				done = true;
			}
		}), data.length);
	}

	// ------------------------------------------------------------------ multipart

	public static final class Multipart {
		public final String boundary = "----ReplayStudio" + UUID.randomUUID().toString().replace("-", "");
		final List<byte[]> parts = new ArrayList<>();

		public Multipart field(String name, String value) {
			String h = "--" + boundary + "\r\nContent-Disposition: form-data; name=\"" + name + "\"\r\n\r\n";
			parts.add(h.getBytes(StandardCharsets.UTF_8));
			parts.add((value == null ? "" : value).getBytes(StandardCharsets.UTF_8));
			parts.add("\r\n".getBytes(StandardCharsets.UTF_8));
			return this;
		}

		public Multipart file(String name, String filename, String contentType, byte[] data) {
			String h = "--" + boundary + "\r\nContent-Disposition: form-data; name=\"" + name + "\"; filename=\"" + filename.replace("\"", "") + "\"\r\n"
				+ "Content-Type: " + contentType + "\r\n\r\n";
			parts.add(h.getBytes(StandardCharsets.UTF_8));
			parts.add(data);
			parts.add("\r\n".getBytes(StandardCharsets.UTF_8));
			return this;
		}

		public byte[] build() {
			ByteArrayOutputStream o = new ByteArrayOutputStream();
			try {
				for (byte[] p : parts) o.write(p);
				o.write(("--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
			} catch (IOException ignored) {
			}
			return o.toByteArray();
		}

		public String contentType() {
			return "multipart/form-data; boundary=" + boundary;
		}
	}

	public static Resp multipart(String url, Map<String, String> headers, Multipart mp, Progress p) throws IOException {
		Map<String, String> h = new LinkedHashMap<>();
		if (headers != null) h.putAll(headers);
		h.put("Content-Type", mp.contentType());
		return send("POST", url, h, progressBody(mp.build(), p));
	}

	public static String mime(Path file) {
		String n = file.getFileName().toString().toLowerCase();
		if (n.endsWith(".png")) return "image/png";
		if (n.endsWith(".jpg") || n.endsWith(".jpeg")) return "image/jpeg";
		if (n.endsWith(".gif")) return "image/gif";
		if (n.endsWith(".webp")) return "image/webp";
		if (n.endsWith(".mov")) return "video/quicktime";
		if (n.endsWith(".webm")) return "video/webm";
		if (n.endsWith(".mkv")) return "video/x-matroska";
		if (n.endsWith(".wav")) return "audio/wav";
		if (n.endsWith(".mp3")) return "audio/mpeg";
		return "video/mp4";
	}

	public static boolean isImage(Path file) {
		String n = file.getFileName().toString().toLowerCase();
		return n.endsWith(".png") || n.endsWith(".jpg") || n.endsWith(".jpeg") || n.endsWith(".gif") || n.endsWith(".webp");
	}
}
