package dev.glchd.modhub.getmods;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

/**
 * Lists a Google Drive folder without an API key or sign-in, through Drive's public embedded folder view.
 * That only works for folders shared as "Anyone with the link"; private folders answer 401 and we say so.
 */
public final class DriveClient {
	public static final class NotShared extends IOException {
		public NotShared() {
			super("This Drive folder isn't shared publicly. Its owner needs Share > General access > \"Anyone with the link\" (Viewer).");
		}
	}

	public record Entry(String id, String name, boolean folder) {
	}

	/** A folder listing picked for this Minecraft version. */
	public record Listing(String folderId, String folderName, List<Entry> jars, String note) {
	}

	private static final Pattern ENTRY = Pattern.compile("id=\"entry-([A-Za-z0-9_-]{10,})\"");
	private static final Pattern TITLE = Pattern.compile("class=\"flip-entry-title\"[^>]*>([^<]*)<");
	private static final Pattern MCVER = Pattern.compile("mc(\\d+\\.\\d+(?:\\.\\d+)?)");

	private DriveClient() {
	}

	/** Accepts a folder link (…/folders/ID…, …?id=ID) or a bare id. */
	public static @Nullable String folderId(String linkOrId) {
		String s = linkOrId == null ? "" : linkOrId.trim();
		Matcher m = Pattern.compile("folders/([A-Za-z0-9_-]{10,})").matcher(s);
		if (m.find()) {
			return m.group(1);
		}
		m = Pattern.compile("[?&]id=([A-Za-z0-9_-]{10,})").matcher(s);
		if (m.find()) {
			return m.group(1);
		}
		return s.matches("[A-Za-z0-9_-]{10,}") ? s : null;
	}

	static String unescape(String s) {
		return s.replace("&amp;", "&").replace("&#39;", "'").replace("&quot;", "\"").replace("&lt;", "<").replace("&gt;", ">").trim();
	}

	public static List<Entry> list(String folderId) throws IOException {
		String html;
		try {
			html = Http.get(GetModsConfig.DRIVE + "/embeddedfolderview?id=" + Http.enc(folderId), Map.of("Accept", "text/html"));
		} catch (Http.HttpError e) {
			if (e.status == 401 || e.status == 403 || e.status == 404) {
				throw new NotShared();
			}
			throw e;
		}
		if (!html.contains("flip-entry") && (html.contains("ServiceLogin") || html.contains("accounts.google.com"))) {
			throw new NotShared();
		}
		List<Entry> out = new ArrayList<>();
		Matcher m = ENTRY.matcher(html);
		List<int[]> starts = new ArrayList<>();
		List<String> ids = new ArrayList<>();
		while (m.find()) {
			starts.add(new int[] {m.start()});
			ids.add(m.group(1));
		}
		for (int i = 0; i < ids.size(); i++) {
			int a = starts.get(i)[0];
			int b = i + 1 < ids.size() ? starts.get(i + 1)[0] : html.length();
			String chunk = html.substring(a, b);
			Matcher t = TITLE.matcher(chunk);
			String name = t.find() ? unescape(t.group(1)) : ids.get(i);
			boolean folder = chunk.contains("/drive/folders/" + ids.get(i)) || chunk.contains("/folderview?id=" + ids.get(i));
			out.add(new Entry(ids.get(i), name, folder));
		}
		return out;
	}

	/** Lists a folder and picks the right place for this Minecraft version: a subfolder named after it if there is one. */
	public static Listing listForVersion(String folderId, String folderName, String mc) throws IOException {
		List<Entry> root = list(folderId);
		for (Entry e : root) {
			if (e.folder() && e.name().trim().equalsIgnoreCase(mc)) {
				List<Entry> sub = list(e.id());
				return new Listing(e.id(), folderName + " / " + e.name(), jarsFor(sub, mc), "Using the \"" + e.name() + "\" folder for Minecraft " + mc);
			}
		}
		return new Listing(folderId, folderName, jarsFor(root, mc), "Using the top of the folder (no \"" + mc + "\" subfolder)");
	}

	/** .jar files, minus ones whose name says they're for a different Minecraft version (…+mc26.4.jar on 26.3). */
	static List<Entry> jarsFor(List<Entry> entries, String mc) {
		List<Entry> out = new ArrayList<>();
		for (Entry e : entries) {
			if (e.folder() || !e.name().toLowerCase(Locale.ROOT).endsWith(".jar")) {
				continue;
			}
			Matcher m = MCVER.matcher(e.name());
			if (m.find() && !m.group(1).equals(mc)) {
				continue;
			}
			out.add(e);
		}
		return out;
	}

	public static String downloadUrl(String fileId) {
		return GetModsConfig.DRIVE + "/uc?export=download&id=" + Http.enc(fileId);
	}

	/** Drive answers big files with a "can't scan for viruses" page; rebuild its download form's URL. */
	public static @Nullable String confirmUrl(String html) {
		Matcher form = Pattern.compile("<form[^>]*id=\"download-form\"[^>]*action=\"([^\"]+)\"").matcher(html);
		if (!form.find()) {
			form = Pattern.compile("<form[^>]*action=\"([^\"]+)\"[^>]*id=\"download-form\"").matcher(html);
			if (!form.find()) {
				return null;
			}
		}
		StringBuilder url = new StringBuilder(unescape(form.group(1)));
		Matcher in = Pattern.compile("<input[^>]*type=\"hidden\"[^>]*name=\"([^\"]+)\"[^>]*value=\"([^\"]*)\"").matcher(html);
		char sep = url.indexOf("?") >= 0 ? '&' : '?';
		while (in.find()) {
			url.append(sep).append(Http.enc(in.group(1))).append('=').append(Http.enc(unescape(in.group(2))));
			sep = '&';
		}
		return url.toString();
	}
}
