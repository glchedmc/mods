package dev.glchd.replaystudio.core;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

/**
 * Saturn Clips & Photo Studio sidecar metadata (schemaVersion 2). Written as {@code <filename>.json} beside the media
 * file (for frame folders {@code <name>_frames.json} beside the folder), in
 * {@code <game dir>/replaystudio/clips|renders|photos}.
 */
public final class SaturnMeta {
	private SaturnMeta() {
	}

	public static final String[] CATEGORIES = {"highlights", "pvp", "build", "funny", "cinematic", "other"};

	public static final class Track {
		public String id, label;
		public Integer streamIndex;
		public String file; // relative name, or null
		public int sampleRate = 48000, channels;
		public List<String> players;

		public Track(String id, String label, Integer streamIndex, String file, int channels) {
			this.id = id;
			this.label = label;
			this.streamIndex = streamIndex;
			this.file = file;
			this.channels = channels;
		}
	}

	public static final class Meta {
		public String kind = "clip";
		public String timestamp = Instant.now().truncatedTo(ChronoUnit.MILLIS).toString();
		public int width, height;
		public Double duration;
		public String aspect = "16:9";
		public String mcVersion = "";
		public String world = "";
		public String title = "";
		public String caption = "";
		public String category = "highlights";
		public List<String> tags = new ArrayList<>();
		public int povPreset = 0;
		public String povLabel = "First-Person";
		public double fov = 70, yaw, pitch, distance;
		public boolean hasAudio;
		public boolean muxed;
		public boolean hasGameAudio;
		public boolean hasVoiceChat;
		public List<Track> tracks = new ArrayList<>();
		/** Optional music track chosen in the Publish screen (1.4.0). */
		public String musicFile;
		public double musicVolume = 0.6, musicOffsetSec;
	}

	public static String aspectOf(int w, int h) {
		if (h <= 0) return "16:9";
		double r = (double) w / h;
		if (Math.abs(r - 9.0 / 16.0) < 0.03) return "9:16";
		if (Math.abs(r - 16.0 / 9.0) < 0.04) return "16:9";
		if (Math.abs(r - 1) < 0.02) return "1:1";
		return r < 1 ? "9:16" : "16:9";
	}

	public static String category(String c) {
		if (c == null) return "other";
		String t = c.trim().toLowerCase();
		for (String k : CATEGORIES) if (k.equals(t)) return k;
		if (t.equals("shorts") || t.equals("clutch")) return t;
		String slug = t.replaceAll("[^a-z0-9]+", "-").replaceAll("(^-|-$)", "");
		return slug.isEmpty() ? "other" : slug;
	}

	public static String escape(String s) {
		if (s == null) return "";
		StringBuilder b = new StringBuilder();
		for (int i = 0; i < s.length(); i++) {
			char c = s.charAt(i);
			switch (c) {
				case '"' -> b.append("\\\"");
				case '\\' -> b.append("\\\\");
				case '\n' -> b.append("\\n");
				case '\r' -> b.append("\\r");
				case '\t' -> b.append("\\t");
				default -> {
					if (c < 0x20) b.append(String.format("\\u%04x", (int) c));
					else b.append(c);
				}
			}
		}
		return b.toString();
	}

	static String num(double d) {
		if (Math.abs(d - Math.rint(d)) < 1e-9 && Math.abs(d) < 1e15) return Long.toString(Math.round(d)) + (Math.abs(d) < 1000 ? ".0" : "");
		return String.format(java.util.Locale.ROOT, "%.3f", d).replaceAll("0+$", "").replaceAll("\\.$", ".0");
	}

	public static String toJson(Meta m) {
		StringBuilder b = new StringBuilder();
		b.append("{\n");
		b.append("  \"schemaVersion\": 2,\n");
		b.append("  \"kind\": \"").append(escape(m.kind)).append("\",\n");
		b.append("  \"source\": \"replay-studio\",\n");
		b.append("  \"timestamp\": \"").append(escape(m.timestamp)).append("\",\n");
		b.append("  \"width\": ").append(m.width).append(",\n");
		b.append("  \"height\": ").append(m.height).append(",\n");
		if (m.duration != null) b.append("  \"duration\": ").append(num(m.duration)).append(",\n");
		b.append("  \"aspect\": \"").append(escape(m.aspect)).append("\",\n");
		b.append("  \"mcVersion\": \"").append(escape(m.mcVersion)).append("\",\n");
		b.append("  \"world\": \"").append(escape(m.world)).append("\",\n");
		b.append("  \"title\": \"").append(escape(m.title)).append("\",\n");
		b.append("  \"caption\": \"").append(escape(m.caption)).append("\",\n");
		b.append("  \"category\": \"").append(escape(category(m.category))).append("\",\n");
		b.append("  \"tags\": [");
		for (int i = 0; i < m.tags.size(); i++) b.append(i > 0 ? ", " : "").append('"').append(escape(m.tags.get(i))).append('"');
		b.append("],\n");
		b.append("  \"pov\": {\n");
		b.append("    \"preset\": \"").append(Pov.saturnPreset(m.povPreset)).append("\",\n");
		b.append("    \"label\": \"").append(escape(m.povLabel)).append("\",\n");
		b.append("    \"id\": \"").append(Pov.IDS[Math.max(0, Math.min(Pov.IDS.length - 1, m.povPreset))]).append("\",\n");
		b.append("    \"fov\": ").append(num(m.fov)).append(",\n");
		b.append("    \"yaw\": ").append(num(m.yaw)).append(",\n");
		b.append("    \"pitch\": ").append(num(m.pitch)).append(",\n");
		b.append("    \"distance\": ").append(num(m.distance)).append("\n");
		b.append("  }");
		if (m.hasAudio || !m.tracks.isEmpty()) {
			b.append(",\n  \"audio\": {\n");
			b.append("    \"muxed\": ").append(m.muxed).append(",\n");
			b.append("    \"hasGameAudio\": ").append(m.hasGameAudio).append(",\n");
			b.append("    \"hasVoiceChat\": ").append(m.hasVoiceChat).append(",\n");
			b.append("    \"tracks\": [");
			for (int i = 0; i < m.tracks.size(); i++) {
				Track t = m.tracks.get(i);
				b.append(i > 0 ? "," : "").append("\n      { \"id\": \"").append(escape(t.id)).append("\", \"label\": \"").append(escape(t.label))
					.append("\", \"streamIndex\": ").append(t.streamIndex == null ? "null" : t.streamIndex.toString())
					.append(", \"file\": ").append(t.file == null ? "null" : "\"" + escape(t.file) + "\"")
					.append(", \"sampleRate\": ").append(t.sampleRate).append(", \"channels\": ").append(t.channels);
				if (t.players != null) {
					b.append(", \"players\": [");
					for (int k = 0; k < t.players.size(); k++) b.append(k > 0 ? ", " : "").append('"').append(escape(t.players.get(k))).append('"');
					b.append("]");
				}
				b.append(" }");
			}
			b.append(m.tracks.isEmpty() ? "]" : "\n    ]");
			b.append("\n  }");
		}
		if (m.musicFile != null && !m.musicFile.isBlank()) {
			b.append(",\n  \"music\": {\n");
			b.append("    \"file\": \"").append(escape(m.musicFile)).append("\",\n");
			b.append("    \"volume\": ").append(num(m.musicVolume)).append(",\n");
			b.append("    \"offsetSec\": ").append(num(m.musicOffsetSec)).append("\n");
			b.append("  }");
		}
		b.append("\n}\n");
		return b.toString();
	}

	/** Sidecar path for a media file or frame folder. */
	public static Path sidecarFor(Path media) {
		if (Files.isDirectory(media)) return media.resolveSibling(media.getFileName() + ".json");
		return media.resolveSibling(media.getFileName() + ".json");
	}

	public static void write(Path media, Meta m) throws java.io.IOException {
		Path sc = sidecarFor(media);
		Path tmp = sc.resolveSibling(sc.getFileName() + ".part");
		Files.writeString(tmp, toJson(m));
		Files.move(tmp, sc, StandardCopyOption.REPLACE_EXISTING);
	}
}
