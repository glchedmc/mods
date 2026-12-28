package dev.glchd.replaystudio.social;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;

/** One-click category presets: default hashtags, YouTube category id and default target platforms. */
public final class Categories {
	public static final class Preset {
		public final String id;
		public final String label;
		public final List<String> hashtags;
		public final int youtubeId;
		public final List<String> platforms;

		Preset(String id, String label, String hashtags, int youtubeId, String platforms) {
			this.id = id;
			this.label = label;
			this.hashtags = List.of(hashtags.split(" "));
			this.youtubeId = youtubeId;
			this.platforms = List.of(platforms.split(" "));
		}
	}

	public static final List<Preset> BUILTIN = List.of(
		new Preset("highlights", "Highlights", "#minecraft #highlights #gaming", 20, "youtube discord x bluesky"),
		new Preset("pvp", "PvP", "#minecraft #pvp #minecraftpvp", 20, "youtube tiktok x discord"),
		new Preset("build", "Build", "#minecraft #minecraftbuilds #building", 20, "instagram youtube reddit discord"),
		new Preset("funny", "Funny", "#minecraft #funny #minecraftmemes", 23, "tiktok youtube instagram discord"),
		new Preset("cinematic", "Cinematic", "#minecraft #cinematic #shaders", 1, "youtube instagram x"),
		new Preset("shorts", "Shorts", "#minecraft #shorts #minecraftshorts", 20, "youtube instagram tiktok discord"),
		new Preset("clutch", "Clutch", "#minecraft #clutch #pvp", 20, "youtube tiktok x discord"),
		new Preset("other", "Other", "#minecraft", 20, "discord"));

	private Categories() {
	}

	public static String id(String label) {
		if (label == null) return "other";
		String s = label.trim().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-").replaceAll("(^-|-$)", "");
		return s.isEmpty() ? "other" : s;
	}

	public static Preset get(String category) {
		String id = id(category);
		for (Preset p : BUILTIN) if (p.id.equals(id)) return p;
		return new Preset(id, category == null || category.isBlank() ? "Other" : category.trim(), "#minecraft #" + id.replace("-", ""), 20, "discord youtube");
	}

	/** Built-in chips plus user-defined custom categories. */
	public static List<Preset> all() {
		List<Preset> out = new ArrayList<>(BUILTIN);
		LinkedHashSet<String> seen = new LinkedHashSet<>();
		for (Preset p : BUILTIN) seen.add(p.id);
		for (String c : Accounts.customCategories()) {
			if (seen.add(id(c))) out.add(get(c));
		}
		return out;
	}

	public static List<String> hashtags(String category) {
		return get(category).hashtags;
	}

	public static int youtubeId(String category) {
		return get(category).youtubeId;
	}

	public static String youtubeName(int id) {
		return switch (id) {
			case 1 -> "Film & Animation";
			case 10 -> "Music";
			case 20 -> "Gaming";
			case 22 -> "People & Blogs";
			case 23 -> "Comedy";
			case 24 -> "Entertainment";
			case 28 -> "Science & Technology";
			default -> "Category " + id;
		};
	}

	/** Caption plus the category hashtags that aren't already in it. */
	public static String withHashtags(String caption, String category, List<String> extraTags) {
		StringBuilder b = new StringBuilder(caption == null ? "" : caption.trim());
		String lower = b.toString().toLowerCase(Locale.ROOT);
		LinkedHashSet<String> tags = new LinkedHashSet<>(hashtags(category));
		if (extraTags != null) {
			for (String t : extraTags) {
				String k = t.trim().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
				if (!k.isEmpty() && !k.equals("local")) tags.add("#" + k);
			}
		}
		for (String t : tags) {
			if (!lower.contains(t.toLowerCase(Locale.ROOT))) {
				if (b.length() > 0) b.append(' ');
				b.append(t);
				lower = b.toString().toLowerCase(Locale.ROOT);
			}
		}
		return b.toString();
	}
}
