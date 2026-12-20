package dev.glchd.seedmap.render;

import dev.glchd.seedmap.config.SeedMapConfig;
import dev.glchd.seedmap.seed.StructureEngine.Mark;
import dev.glchd.seedmap.seed.StructureKind;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Clustering / de-cluttering and drawing of structure icons. */
public final class StructureMarkers {
	private StructureMarkers() {
	}

	/** Which icon wins when several structures share a spot (rare and landmark structures first). */
	private static final StructureKind[] PRIORITY = {
		StructureKind.MANSION, StructureKind.MONUMENT, StructureKind.STRONGHOLD, StructureKind.ANCIENT_CITY, StructureKind.TRIAL,
		StructureKind.VILLAGE, StructureKind.OUTPOST, StructureKind.FORTRESS, StructureKind.BASTION, StructureKind.END_CITY,
		StructureKind.DESERT_TEMPLE, StructureKind.JUNGLE_TEMPLE, StructureKind.IGLOO, StructureKind.SWAMP_HUT, StructureKind.SHIPWRECK,
		StructureKind.TRAIL_RUINS, StructureKind.PORTAL, StructureKind.TREASURE, StructureKind.OCEAN_RUIN, StructureKind.FOSSIL,
		StructureKind.MINESHAFT, StructureKind.OTHER
	};
	private static final int[] RANK = new int[StructureKind.values().length];

	static {
		for (int i = 0; i < PRIORITY.length; i++) {
			RANK[PRIORITY[i].ordinal()] = i;
		}
	}

	/**
	 * Level of detail: when zoomed far out (many blocks per GUI pixel) only the landmarks worth navigating by are shown;
	 * the rest appear as you zoom in. {@code gpp} = blocks per GUI pixel.
	 */
	public static boolean shownAt(StructureKind k, double gpp) {
		int rank = RANK[k.ordinal()];
		if (k == StructureKind.TRIAL && gpp >= 7) {
			return false;
		}
		int maxRank;
		if (gpp >= 14) {
			maxRank = 3; // mansion, monument, stronghold, ancient city
		} else if (gpp >= 7) {
			maxRank = 5; // + trial chambers, village
		} else if (gpp >= 3.5) {
			maxRank = 9; // + outpost, fortress, bastion, end city
		} else if (gpp >= 1.75) {
			maxRank = 15; // + temples, igloo, swamp hut, shipwreck, trail ruins
		} else {
			maxRank = 99;
		}
		return rank <= maxRank;
	}

	public static boolean visible(StructureKind k) {
		return !SeedMapConfig.get().hiddenStructures.contains(k.name());
	}

	public static void toggle(StructureKind k) {
		var set = SeedMapConfig.get().hiddenStructures;
		if (!set.remove(k.name())) {
			set.add(k.name());
		}
		SeedMapConfig.save();
	}

	public static String prettyName(String id) {
		StringBuilder sb = new StringBuilder();
		for (String w : id.split("_")) {
			if (w.isEmpty()) {
				continue;
			}
			if (sb.length() > 0) {
				sb.append(' ');
			}
			sb.append(Character.toUpperCase(w.charAt(0))).append(w.substring(1));
		}
		return sb.toString();
	}

	public static final class Cluster {
		public final Mark head;
		public final List<Mark> members = new ArrayList<>();
		public final double sx, sy;

		Cluster(Mark head, double sx, double sy) {
			this.head = head;
			this.sx = sx;
			this.sy = sy;
			members.add(head);
		}
	}

	/**
	 * Greedy decluttering in screen space: marks are processed by importance; a mark within {@code minDist} GUI px of an
	 * existing cluster joins it (the head's icon is shown with a "+n" badge) instead of drawing on top of it.
	 */
	public static List<Cluster> cluster(List<Mark> marks, double[] viewLeftTopScale, double minDist, int guiW, int guiH) {
		// viewLeftTopScale = {worldLeft, worldTop, blocksPerGuiPx}
		return cluster(marks, (m, out) -> {
			out[0] = (m.x() + 0.5 - viewLeftTopScale[0]) / viewLeftTopScale[2];
			out[1] = (m.z() + 0.5 - viewLeftTopScale[1]) / viewLeftTopScale[2];
		}, minDist, -30, -30, guiW + 30, guiH + 30);
	}

	public interface Projector {
		void project(Mark m, double[] out);
	}

	public static List<Cluster> cluster(List<Mark> marks, Projector proj, double minDist, double minX, double minY, double maxX, double maxY) {
		List<Mark> sorted = new ArrayList<>(marks.size());
		for (Mark m : marks) {
			if (visible(m.kind())) {
				sorted.add(m);
			}
		}
		sorted.sort((a, b) -> RANK[a.kind().ordinal()] != RANK[b.kind().ordinal()] ? Integer.compare(RANK[a.kind().ordinal()], RANK[b.kind().ordinal()])
			: Integer.compare(a.x(), b.x()));
		double[] tmp = new double[2];
		double cell = Math.max(4, minDist);
		Map<Long, List<Cluster>> grid = new HashMap<>();
		List<Cluster> out = new ArrayList<>();
		for (Mark m : sorted) {
			proj.project(m, tmp);
			double sx = tmp[0], sy = tmp[1];
			if (sx < minX || sy < minY || sx > maxX || sy > maxY) {
				continue;
			}
			int gx = (int) Math.floor(sx / cell), gy = (int) Math.floor(sy / cell);
			Cluster hit = null;
			outer:
			for (int dy = -1; dy <= 1; dy++) {
				for (int dx = -1; dx <= 1; dx++) {
					List<Cluster> l = grid.get(((long) (gx + dx) << 32) ^ ((gy + dy) & 0xFFFFFFFFL));
					if (l == null) {
						continue;
					}
					for (Cluster c : l) {
						if (Math.hypot(c.sx - sx, c.sy - sy) < minDist) {
							hit = c;
							break outer;
						}
					}
				}
			}
			if (hit != null) {
				hit.members.add(m);
			} else {
				Cluster c = new Cluster(m, sx, sy);
				out.add(c);
				grid.computeIfAbsent(((long) gx << 32) ^ (gy & 0xFFFFFFFFL), k -> new ArrayList<>()).add(c);
			}
		}
		return out;
	}

	public static void draw(GuiGraphicsExtractor g, Font font, Cluster c, double sx, double sy, float size) {
		Icons.draw(g, Icons.structureId(c.head.kind()), sx, sy, size);
		if (c.members.size() > 1) {
			String s = "+" + (c.members.size() - 1);
			int w = font.width(s);
			float half = Icons.snappedSize(Icons.structureId(c.head.kind()), size) / 2f;
			int bx = (int) Math.round(sx + half - w + 2), by = (int) Math.round(sy + half - 6);
			g.fill(bx - 1, by - 1, bx + w + 1, by + 9, 0xD0101010);
			g.text(font, s, bx, by, 0xFFFFFFFF, false);
		}
	}
}
