package dev.glchd.coordhider;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.ChunkPos;

/** Rewrites coordinate values according to the current hide / offset / Y-only mode. */
public final class CoordMask {
	/** Typical "XYZ: 1.234 / 64.00000 / -89.1" or "12.3 / 64 / -8" runs. */
	private static final Pattern XYZ_TRIPLE = Pattern.compile(
		"(?i)(?:XYZ:\\s*)?(-?\\d+(?:\\.\\d+)?)\\s*/\\s*(-?\\d+(?:\\.\\d+)?)\\s*/\\s*(-?\\d+(?:\\.\\d+)?)"
	);
	private static final Pattern BLOCK_LINE = Pattern.compile("(?i)(Block:\\s*)(-?\\d+)\\s+(-?\\d+)\\s+(-?\\d+)");
	private static final Pattern TARGETED = Pattern.compile("(?i)(Targeted (?:Block|Fluid):\\s*)(-?\\d+),\\s*(-?\\d+),\\s*(-?\\d+)");
	private static final Pattern SECTION = Pattern.compile("(?i)(Section-relative:\\s*)(\\d{1,2})\\s+(\\d{1,2})\\s+(\\d{1,2})");
	private static final Pattern CHUNK_LINE = Pattern.compile("(?i)(Chunk:\\s*)(-?\\d+)\\s+(-?\\d+)\\s+(-?\\d+)(.*)");
	/** Loose "x: 123 z: 456" style used by some HUDs. */
	private static final Pattern LABELED = Pattern.compile("(?i)(?<![A-Za-z])([xXzZ])\\s*[:=]\\s*(-?\\d+(?:\\.\\d+)?)");

	private CoordMask() {
	}

	public static BlockPos maskBlock(BlockPos real) {
		CoordHiderConfig cfg = CoordHiderConfig.get();
		return switch (cfg.mode()) {
			case HIDE -> new BlockPos(0, cfg.offsetY ? 0 : real.getY(), 0);
			case Y_ONLY -> new BlockPos(0, y(real.getY(), cfg), 0);
			case OFFSET -> new BlockPos(real.getX() + cfg.offsetX, y(real.getY(), cfg), real.getZ() + cfg.offsetZ);
		};
	}

	public static double maskX(double x) {
		CoordHiderConfig cfg = CoordHiderConfig.get();
		return switch (cfg.mode()) {
			case HIDE, Y_ONLY -> 0.0;
			case OFFSET -> x + cfg.offsetX;
		};
	}

	public static double maskY(double y) {
		CoordHiderConfig cfg = CoordHiderConfig.get();
		if (cfg.mode() == CoordHiderConfig.Mode.HIDE && !cfg.offsetY) {
			return y; // still hide via formatHide, not here
		}
		return y(y, cfg);
	}

	public static double maskZ(double z) {
		CoordHiderConfig cfg = CoordHiderConfig.get();
		return switch (cfg.mode()) {
			case HIDE, Y_ONLY -> 0.0;
			case OFFSET -> z + cfg.offsetZ;
		};
	}

	private static int y(int y, CoordHiderConfig cfg) {
		return cfg.offsetY ? y + cfg.offsetYAmount : y;
	}

	private static double y(double y, CoordHiderConfig cfg) {
		return cfg.offsetY ? y + cfg.offsetYAmount : y;
	}

	public static String xyz(double x, double y, double z) {
		CoordHiderConfig cfg = CoordHiderConfig.get();
		return switch (cfg.mode()) {
			case HIDE -> "XYZ: ??? / ??? / ???";
			case Y_ONLY -> String.format(Locale.ROOT, "XYZ: ??? / %.5f / ???", y(y, cfg));
			case OFFSET -> String.format(Locale.ROOT, "XYZ: %.3f / %.5f / %.3f", x + cfg.offsetX, y(y, cfg), z + cfg.offsetZ);
		};
	}

	public static String block(BlockPos pos) {
		CoordHiderConfig cfg = CoordHiderConfig.get();
		return switch (cfg.mode()) {
			case HIDE -> "Block: ??? ??? ???";
			case Y_ONLY -> "Block: ??? " + y(pos.getY(), cfg) + " ???";
			case OFFSET -> {
				BlockPos m = maskBlock(pos);
				yield String.format(Locale.ROOT, "Block: %d %d %d", m.getX(), m.getY(), m.getZ());
			}
		};
	}

	public static String chunk(BlockPos feet) {
		CoordHiderConfig cfg = CoordHiderConfig.get();
		return switch (cfg.mode()) {
			case HIDE -> "Chunk: ??? ??? ??? [?? ?? in r.??.??.mca]";
			case Y_ONLY -> {
				int sy = SectionPos.blockToSectionCoord(y(feet.getY(), cfg));
				yield "Chunk: ??? " + sy + " ??? [?? ?? in r.??.??.mca]";
			}
			case OFFSET -> {
				BlockPos m = maskBlock(feet);
				ChunkPos chunkPos = ChunkPos.containing(m);
				yield String.format(
					Locale.ROOT,
					"Chunk: %d %d %d [%d %d in r.%d.%d.mca]",
					chunkPos.x(),
					SectionPos.blockToSectionCoord(m.getY()),
					chunkPos.z(),
					chunkPos.getRegionLocalX(),
					chunkPos.getRegionLocalZ(),
					chunkPos.getRegionX(),
					chunkPos.getRegionZ()
				);
			}
		};
	}

	public static String sectionRelative(BlockPos feet) {
		CoordHiderConfig cfg = CoordHiderConfig.get();
		return switch (cfg.mode()) {
			case HIDE -> "Section-relative: ?? ?? ??";
			case Y_ONLY -> String.format(Locale.ROOT, "Section-relative: ?? %02d ??", y(feet.getY(), cfg) & 15);
			case OFFSET -> {
				BlockPos m = maskBlock(feet);
				yield String.format(Locale.ROOT, "Section-relative: %02d %02d %02d", m.getX() & 15, m.getY() & 15, m.getZ() & 15);
			}
		};
	}

	public static String targeted(String prefix, BlockPos pos) {
		CoordHiderConfig cfg = CoordHiderConfig.get();
		return switch (cfg.mode()) {
			case HIDE -> prefix + ": ???, ???, ???";
			case Y_ONLY -> prefix + ": ???, " + y(pos.getY(), cfg) + ", ???";
			case OFFSET -> {
				BlockPos m = maskBlock(pos);
				yield prefix + ": " + m.getX() + ", " + m.getY() + ", " + m.getZ();
			}
		};
	}

	/** Best-effort redaction of coordinate-looking strings on other HUDs. */
	public static String redactHud(String text) {
		if (text == null || text.isEmpty() || !CoordHiderMod.redactOtherHudText()) {
			return text;
		}
		String out = text;
		out = replaceTriple(out, XYZ_TRIPLE);
		out = replaceBlock(out, BLOCK_LINE);
		out = replaceTargeted(out, TARGETED);
		out = replaceSection(out, SECTION);
		out = replaceChunk(out, CHUNK_LINE);
		if (CoordHiderConfig.get().mode() != CoordHiderConfig.Mode.OFFSET) {
			out = redactLabeled(out);
		} else {
			out = offsetLabeled(out);
		}
		return out;
	}

	public static List<String> redactTargetedLines(List<String> lines, BlockPos pos) {
		if (lines == null || lines.isEmpty() || !CoordHiderMod.active()) {
			return lines;
		}
		List<String> out = new ArrayList<>(lines.size());
		for (String line : lines) {
			if (line != null && (line.contains("Targeted Block:") || line.contains("Targeted Fluid:"))) {
				String prefix = line.contains("Fluid") ? "Targeted Fluid" : "Targeted Block";
				// Keep any formatting codes that were prepended (underline).
				int idx = line.indexOf("Targeted");
				String lead = idx > 0 ? line.substring(0, idx) : "";
				out.add(lead + targeted(prefix, pos));
			} else {
				out.add(line);
			}
		}
		return out;
	}

	private static String replaceTriple(String text, Pattern p) {
		Matcher m = p.matcher(text);
		StringBuilder sb = new StringBuilder();
		boolean found = false;
		while (m.find()) {
			found = true;
			double x = parse(m.group(1));
			double y = parse(m.group(2));
			double z = parse(m.group(3));
			boolean hadPrefix = m.group().toUpperCase(Locale.ROOT).contains("XYZ");
			String repl = xyz(x, y, z);
			if (!hadPrefix) {
				repl = repl.startsWith("XYZ: ") ? repl.substring(5) : repl;
			}
			m.appendReplacement(sb, Matcher.quoteReplacement(repl));
		}
		if (!found) {
			return text;
		}
		m.appendTail(sb);
		return sb.toString();
	}

	private static String replaceBlock(String text, Pattern p) {
		Matcher m = p.matcher(text);
		if (!m.find()) {
			return text;
		}
		BlockPos pos = new BlockPos(atoi(m.group(2)), atoi(m.group(3)), atoi(m.group(4)));
		return m.replaceFirst(Matcher.quoteReplacement(block(pos)));
	}

	private static String replaceTargeted(String text, Pattern p) {
		Matcher m = p.matcher(text);
		if (!m.find()) {
			return text;
		}
		BlockPos pos = new BlockPos(atoi(m.group(2)), atoi(m.group(3)), atoi(m.group(4)));
		String prefix = m.group(1).replaceAll(":\\s*$", "");
		return m.replaceFirst(Matcher.quoteReplacement(targeted(prefix, pos)));
	}

	private static String replaceSection(String text, Pattern p) {
		Matcher m = p.matcher(text);
		if (!m.find()) {
			return text;
		}
		// Reconstruct a feet pos from section-relative is lossy; just mask the displayed numbers.
		int lx = atoi(m.group(2));
		int ly = atoi(m.group(3));
		int lz = atoi(m.group(4));
		return m.replaceFirst(Matcher.quoteReplacement(sectionRelative(new BlockPos(lx, ly, lz))));
	}

	private static String replaceChunk(String text, Pattern p) {
		Matcher m = p.matcher(text);
		if (!m.find()) {
			return text;
		}
		int cx = atoi(m.group(2));
		int cy = atoi(m.group(3));
		int cz = atoi(m.group(4));
		BlockPos feet = new BlockPos(cx * 16, cy * 16, cz * 16);
		return m.replaceFirst(Matcher.quoteReplacement(chunk(feet)));
	}

	private static String redactLabeled(String text) {
		CoordHiderConfig.Mode mode = CoordHiderConfig.get().mode();
		Matcher m = LABELED.matcher(text);
		StringBuilder sb = new StringBuilder();
		boolean found = false;
		while (m.find()) {
			found = true;
			String axis = m.group(1);
			if (mode == CoordHiderConfig.Mode.Y_ONLY) {
				m.appendReplacement(sb, Matcher.quoteReplacement(axis + ": ???"));
			} else {
				m.appendReplacement(sb, Matcher.quoteReplacement(axis + ": ???"));
			}
		}
		if (!found) {
			return text;
		}
		m.appendTail(sb);
		return sb.toString();
	}

	private static String offsetLabeled(String text) {
		CoordHiderConfig cfg = CoordHiderConfig.get();
		Matcher m = LABELED.matcher(text);
		StringBuilder sb = new StringBuilder();
		boolean found = false;
		while (m.find()) {
			found = true;
			String axis = m.group(1);
			double v = parse(m.group(2));
			char a = Character.toLowerCase(axis.charAt(0));
			double n = a == 'x' ? v + cfg.offsetX : a == 'z' ? v + cfg.offsetZ : y(v, cfg);
			String formatted = m.group(2).contains(".") ? String.format(Locale.ROOT, "%s: %.3f", axis, n) : String.format(Locale.ROOT, "%s: %d", axis, (int) Math.round(n));
			m.appendReplacement(sb, Matcher.quoteReplacement(formatted));
		}
		if (!found) {
			return text;
		}
		m.appendTail(sb);
		return sb.toString();
	}

	private static double parse(String s) {
		try {
			return Double.parseDouble(s);
		} catch (Exception e) {
			return 0;
		}
	}

	private static int atoi(String s) {
		try {
			return Integer.parseInt(s);
		} catch (Exception e) {
			return 0;
		}
	}
}
