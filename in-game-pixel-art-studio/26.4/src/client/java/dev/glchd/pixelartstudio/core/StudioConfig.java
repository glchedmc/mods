package dev.glchd.pixelartstudio.core;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/** Settings, saved gallery (up to 12 artworks) and the in-progress canvas, stored in config/pixelartstudio.json. */
public final class StudioConfig {
	public static final int MAX_ARTWORKS = 12;

	public boolean enabled = true;
	public boolean soundEffects = true;
	public int defaultSize = 16;
	public boolean showGrid = true;
	public boolean showBlockCounts = true;
	public boolean mirror = false;
	public int onlineWins = 0;
	public int onlineLosses = 0;
	public int onlineDraws = 0;
	public int bestOnlineScore = 0;
	public List<Artwork> gallery = new ArrayList<>();
	/** The canvas as it was when the studio was last closed, so drawings survive restarts. */
	public String currentSize = "";
	public String current = "";

	public static final class Artwork {
		public String name = "";
		public int size = 16;
		public String data = "";
		public long savedAt = 0;

		public Artwork() {
		}

		public Artwork(String name, int size, String data, long savedAt) {
			this.name = name;
			this.size = size;
			this.data = data;
			this.savedAt = savedAt;
		}
	}

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	public void sanitize() {
		if (!PixelCanvas.validSize(defaultSize)) defaultSize = 16;
		if (gallery == null) gallery = new ArrayList<>();
		Iterator<Artwork> it = gallery.iterator();
		while (it.hasNext()) {
			Artwork a = it.next();
			if (a == null || !PixelCanvas.validSize(a.size) || PixelCanvas.decode(a.data, a.size) == null) {
				it.remove();
				continue;
			}
			if (a.name == null || a.name.isBlank()) a.name = "Untitled";
			if (a.name.length() > 24) a.name = a.name.substring(0, 24);
		}
		while (gallery.size() > MAX_ARTWORKS) gallery.remove(gallery.size() - 1);
		if (current == null) current = "";
		if (currentSize == null) currentSize = "";
	}

	public boolean galleryFull() {
		return gallery.size() >= MAX_ARTWORKS;
	}

	/** Saves (or overwrites an artwork with the same name). Returns false when the gallery is full. */
	public boolean saveArtwork(String name, int size, String data, long now) {
		String n = name == null || name.isBlank() ? "Artwork " + (gallery.size() + 1) : name.strip();
		if (n.length() > 24) n = n.substring(0, 24);
		for (Artwork a : gallery) {
			if (a.name.equalsIgnoreCase(n)) {
				a.size = size;
				a.data = data;
				a.savedAt = now;
				return true;
			}
		}
		if (galleryFull()) return false;
		gallery.add(0, new Artwork(n, size, data, now));
		return true;
	}

	public void deleteArtwork(int index) {
		if (index >= 0 && index < gallery.size()) gallery.remove(index);
	}

	public static StudioConfig load(Path file) {
		StudioConfig c = null;
		try {
			if (Files.exists(file)) c = GSON.fromJson(Files.readString(file, StandardCharsets.UTF_8), StudioConfig.class);
		} catch (Exception e) {
			c = null;
		}
		if (c == null) c = new StudioConfig();
		c.sanitize();
		return c;
	}

	public void save(Path file) throws Exception {
		sanitize();
		if (file.getParent() != null) Files.createDirectories(file.getParent());
		Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
		Files.writeString(tmp, GSON.toJson(this), StandardCharsets.UTF_8);
		Files.move(tmp, file, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
	}
}
