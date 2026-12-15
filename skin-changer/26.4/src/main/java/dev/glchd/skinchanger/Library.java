package dev.glchd.skinchanger;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;

/** The skins folder (config/skin-changer/skins): every PNG in it is a library skin. Arm style is kept in variants.json. */
public final class Library {
	public static final class Entry {
		public final String file;
		public final String name;
		public int[] pixels;
		public boolean slim;
		public String error;

		Entry(String file) {
			this.file = file;
			this.name = file.substring(0, file.length() - 4);
		}
	}

	private static final Gson GSON = new Gson();
	public static final List<Entry> entries = new ArrayList<>();
	private static Map<String, String> variants = new HashMap<>();

	private Library() {
	}

	public static void reload() {
		entries.clear();
		Path dir = Cfg.skinsDir();
		try {
			Files.createDirectories(dir);
			Path vf = dir.resolve("variants.json");
			variants = Files.exists(vf) ? GSON.fromJson(Files.readString(vf), new TypeToken<Map<String, String>>() {
			}.getType()) : new HashMap<>();
			if (variants == null) {
				variants = new HashMap<>();
			}
			try (Stream<Path> s = Files.list(dir)) {
				s.filter(p -> p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".png")).sorted().forEach(p -> {
					Entry e = new Entry(p.getFileName().toString());
					try {
						e.pixels = SkinImage.read(p);
					} catch (Exception ex) {
						e.error = ex.getMessage();
					}
					e.slim = "slim".equals(variants.get(e.file));
					entries.add(e);
				});
			}
		} catch (Exception e) {
			SkinChanger.LOGGER.warn("Skin Changer: could not read the skins folder ({})", e.toString());
		}
	}

	public static Entry byFile(String file) {
		for (Entry e : entries) {
			if (e.file.equals(file)) {
				return e;
			}
		}
		return null;
	}

	public static String safeName(String raw) {
		String s = raw == null ? "" : raw.trim().replaceAll("[^A-Za-z0-9 _.-]", "").replace(' ', '_');
		if (s.toLowerCase(Locale.ROOT).endsWith(".png")) {
			s = s.substring(0, s.length() - 4);
		}
		return s.isEmpty() ? "my_skin" : s.length() > 40 ? s.substring(0, 40) : s;
	}

	/** Saves a skin to the folder (overwrites a file of the same name) and returns its file name. */
	public static String save(String name, int[] px, boolean slim) throws Exception {
		String file = safeName(name) + ".png";
		SkinImage.write(px, Cfg.skinsDir().resolve(file));
		setSlim(file, slim);
		reload();
		return file;
	}

	public static void setSlim(String file, boolean slim) {
		variants.put(file, slim ? "slim" : "classic");
		try {
			Files.writeString(Cfg.skinsDir().resolve("variants.json"), GSON.toJson(variants));
		} catch (Exception e) {
			SkinChanger.LOGGER.warn("Skin Changer: could not save variants.json ({})", e.toString());
		}
		Entry e = byFile(file);
		if (e != null) {
			e.slim = slim;
		}
	}
}
