package dev.glchd.seedmap.render;

import dev.glchd.seedmap.seed.StructureKind;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;

/**
 * All map icons: original pixel art drawn for this mod (see assets/seed_map/icons.txt) packed into one atlas texture,
 * each with a 1px dark outline added automatically. Icons are always blitted at an integer multiple of their pixels in
 * <i>framebuffer</i> pixels, so they stay perfectly crisp at every GUI scale.
 */
public final class Icons {
	public static final int CELL = 16;
	private static final int COLS = 8;
	private static final int OUTLINE = 0xFF101010;

	public record Icon(int index, int u, int v, int w, int h) {
	}

	private static final Map<String, Icon> ICONS = new LinkedHashMap<>();
	private static final Map<String, int[]> PIXELS = new LinkedHashMap<>();
	private static MapTexture atlas;
	private static int atlasW, atlasH;
	private static boolean loaded;

	private Icons() {
	}

	private static synchronized void load() {
		if (loaded) {
			return;
		}
		loaded = true;
		Map<Character, Integer> pal = new HashMap<>();
		Map<String, List<String>> rows = new LinkedHashMap<>();
		try (InputStream in = Icons.class.getResourceAsStream("/assets/seed_map/icons.txt")) {
			BufferedReader br = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
			String line;
			List<String> cur = null;
			while ((line = br.readLine()) != null) {
				if (line.startsWith("@")) {
					pal.put(line.charAt(1), 0xFF000000 | Integer.parseInt(line.substring(3, 9), 16));
				} else if (line.startsWith("[")) {
					cur = new ArrayList<>();
					rows.put(line.substring(1, line.indexOf(']')), cur);
				} else if (cur != null && !line.isEmpty() && !line.startsWith("#")) {
					cur.add(line);
				}
			}
		} catch (IOException | RuntimeException e) {
			throw new IllegalStateException("cannot read icons.txt", e);
		}
		// built-in category fallbacks for mobs without their own head
		rows.put("mob:hostile", fallback('h'));
		rows.put("mob:passive", fallback('p'));
		rows.put("mob:neutral", fallback('n'));
		rows.put("mob:boss", fallback('b'));
		pal.put('#', 0xFF000000);
		int n = rows.size();
		atlasW = COLS * CELL;
		atlasH = ((n + COLS - 1) / COLS) * CELL;
		int[] px = new int[atlasW * atlasH];
		int idx = 0;
		for (Map.Entry<String, List<String>> e : rows.entrySet()) {
			List<String> r = e.getValue();
			int size = r.size();
			boolean mob = e.getKey().startsWith("mob:");
			int off = (CELL - size) / 2;
			int[] cell = new int[CELL * CELL];
			for (int y = 0; y < size; y++) {
				String row = r.get(y);
				for (int x = 0; x < size && x < row.length(); x++) {
					char ch = row.charAt(x);
					if (ch != '.') {
						Integer c = pal.get(ch);
						if (c == null && e.getKey().startsWith("mob:") && FALLBACK_PAL.containsKey(ch)) {
							c = FALLBACK_PAL.get(ch);
						}
						if (c != null) {
							cell[(y + off) * CELL + x + off] = c;
						}
					}
				}
			}
			int[] out = cell.clone();
			for (int y = 0; y < CELL; y++) {
				for (int x = 0; x < CELL; x++) {
					if (cell[y * CELL + x] == 0) {
						boolean edge = (x > 0 && cell[y * CELL + x - 1] != 0) || (x < CELL - 1 && cell[y * CELL + x + 1] != 0)
							|| (y > 0 && cell[(y - 1) * CELL + x] != 0) || (y < CELL - 1 && cell[(y + 1) * CELL + x] != 0);
						if (edge) {
							out[y * CELL + x] = OUTLINE;
						}
					}
				}
			}
			int cu = (idx % COLS) * CELL;
			int cv = (idx / COLS) * CELL;
			for (int y = 0; y < CELL; y++) {
				System.arraycopy(out, y * CELL, px, (cv + y) * atlasW + cu, CELL);
			}
			Icon icon = mob ? new Icon(idx, cu + (CELL - size) / 2 - 1, cv + (CELL - size) / 2 - 1, size + 2, size + 2) : new Icon(idx, cu, cv, CELL, CELL);
			ICONS.put(e.getKey(), icon);
			idx++;
		}
		PIXELS.put("atlas", px);
	}

	private static final Map<Character, Integer> FALLBACK_PAL = new HashMap<>();

	/** Generated "head" for a mob category: coloured square with eyes (and a crown for bosses). */
	private static List<String> fallback(char cat) {
		char base, dark;
		switch (cat) {
			case 'h' -> {
				base = '1';
				dark = '2';
				FALLBACK_PAL.put('1', 0xFFE04848);
				FALLBACK_PAL.put('2', 0xFF9C2A2A);
			}
			case 'p' -> {
				base = '3';
				dark = '4';
				FALLBACK_PAL.put('3', 0xFF6FD05A);
				FALLBACK_PAL.put('4', 0xFF3F8F34);
			}
			case 'n' -> {
				base = '5';
				dark = '6';
				FALLBACK_PAL.put('5', 0xFFF0B040);
				FALLBACK_PAL.put('6', 0xFFA0701C);
			}
			default -> {
				base = '7';
				dark = '8';
				FALLBACK_PAL.put('7', 0xFFB060E8);
				FALLBACK_PAL.put('8', 0xFF6A2A9C);
			}
		}
		FALLBACK_PAL.put('w', 0xFFFFFFFF);
		FALLBACK_PAL.put('k', 0xFF1B1B1B);
		FALLBACK_PAL.put('y', 0xFFF2D24A);
		String b = String.valueOf(base), d = String.valueOf(dark);
		List<String> r = new ArrayList<>();
		if (cat == 'b') {
			r.add("y.y..y.y");
			r.add("yyyyyyyy");
		} else {
			r.add(d.repeat(8));
			r.add(b.repeat(8));
		}
		r.add(b + "kk" + b + b + "kk" + b);
		r.add(b + "wk" + b + b + "wk" + b);
		r.add(b.repeat(8));
		switch (cat) {
			case 'h' -> r.add(b + b + "kkkk" + b + b);
			case 'p' -> r.add(b + b + b + "kk" + b + b + b);
			case 'n' -> r.add(b + b + "kkkk" + b + b);
			default -> r.add(b + "k" + b + "kk" + b + "k" + b);
		}
		r.add(b.repeat(8));
		r.add(d.repeat(8));
		return r;
	}

	private static synchronized void ensureTexture() {
		load();
		if (atlas == null) {
			atlas = new MapTexture("icons", atlasW, atlasH);
			atlas.upload(PIXELS.get("atlas"));
		}
	}

	public static Icon icon(String id) {
		load();
		return ICONS.get(id);
	}

	public static boolean has(String id) {
		load();
		return ICONS.containsKey(id);
	}

	public static String structureId(StructureKind k) {
		return switch (k) {
			case VILLAGE -> "village";
			case OUTPOST -> "outpost";
			case MANSION -> "mansion";
			case MONUMENT -> "monument";
			case OCEAN_RUIN -> "ocean_ruin";
			case SHIPWRECK -> "shipwreck";
			case TREASURE -> "treasure";
			case DESERT_TEMPLE -> "desert_temple";
			case JUNGLE_TEMPLE -> "jungle_temple";
			case SWAMP_HUT -> "swamp_hut";
			case IGLOO -> "igloo";
			case PORTAL -> "portal";
			case ANCIENT_CITY -> "ancient_city";
			case TRAIL_RUINS -> "trail_ruins";
			case TRIAL -> "trial";
			case STRONGHOLD -> "stronghold";
			case MINESHAFT -> "mineshaft";
			case FORTRESS -> "fortress";
			case BASTION -> "bastion";
			case END_CITY -> "end_city";
			case FOSSIL -> "fossil";
			default -> "other";
		};
	}

	/**
	 * Draws an icon centred on (cx, cy) in GUI coordinates, aiming at {@code guiSize} GUI pixels but snapped to a whole
	 * multiple of the icon's own pixels in framebuffer pixels (so it is never blurry or uneven).
	 */
	public static void draw(GuiGraphicsExtractor g, String id, double cx, double cy, float guiSize, int tint) {
		Icon ic = ICONS.get(id);
		if (ic == null) {
			load();
			ic = ICONS.get(id);
			if (ic == null) {
				return;
			}
		}
		ensureTexture();
		float scale = (float) Minecraft.getInstance().getWindow().getGuiScale();
		int k = Math.max(1, Math.round(guiSize * scale / ic.w));
		int physW = ic.w * k;
		int physH = ic.h * k;
		long px = Math.round(cx * scale - physW / 2.0);
		long py = Math.round(cy * scale - physH / 2.0);
		g.pose().pushMatrix();
		g.pose().scale(1f / scale, 1f / scale);
		g.blit(RenderPipelines.GUI_TEXTURED, atlas.id, (int) px, (int) py, ic.u, ic.v, physW, physH, ic.w, ic.h, atlasW, atlasH, tint);
		g.pose().popMatrix();
	}

	/** Like {@link #draw} but rotated about its centre; angle in radians, 0 = pointing up the screen, clockwise positive. */
	public static void drawRotated(GuiGraphicsExtractor g, String id, double cx, double cy, float guiSize, double angle, int tint) {
		Icon ic = ICONS.get(id);
		if (ic == null) {
			load();
			ic = ICONS.get(id);
			if (ic == null) {
				return;
			}
		}
		ensureTexture();
		float scale = (float) Minecraft.getInstance().getWindow().getGuiScale();
		int k = Math.max(1, Math.round(guiSize * scale / ic.w));
		int physW = ic.w * k;
		int physH = ic.h * k;
		g.pose().pushMatrix();
		g.pose().translate((float) cx, (float) cy);
		g.pose().scale(1f / scale, 1f / scale);
		g.pose().rotate((float) angle);
		g.blit(RenderPipelines.GUI_TEXTURED, atlas.id, -physW / 2, -physH / 2, ic.u, ic.v, physW, physH, ic.w, ic.h, atlasW, atlasH, tint);
		g.pose().popMatrix();
	}

	public static void draw(GuiGraphicsExtractor g, String id, double cx, double cy, float guiSize) {
		draw(g, id, cx, cy, guiSize, 0xFFFFFFFF);
	}

	/** Size an icon will actually be drawn at, in GUI pixels. */
	public static float snappedSize(String id, float guiSize) {
		Icon ic = icon(id);
		if (ic == null) {
			return guiSize;
		}
		float scale = (float) Minecraft.getInstance().getWindow().getGuiScale();
		int k = Math.max(1, Math.round(guiSize * scale / ic.w));
		return ic.w * k / scale;
	}

	public static void close() {
		if (atlas != null) {
			atlas.close();
			atlas = null;
		}
	}
}
