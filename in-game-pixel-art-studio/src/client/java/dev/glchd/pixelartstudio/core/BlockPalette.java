package dev.glchd.pixelartstudio.core;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * The 24 curated building-block colours of the studio. Every swatch is a real vanilla block, so any drawing can be
 * rebuilt in survival; the hex values are the average top-face map colours of those blocks.
 * Index 0 is also used as the paper background; an empty cell is stored as {@link #EMPTY}.
 */
public final class BlockPalette {
	public static final int EMPTY = -1;

	public record Swatch(String id, String name, int rgb) {
		public int argb() {
			return 0xFF000000 | rgb;
		}
	}

	public static final Swatch[] SWATCHES = {
		new Swatch("white_concrete", "White Concrete", 0xCFD5D6),
		new Swatch("light_gray_concrete", "Light Gray Concrete", 0x7D7D73),
		new Swatch("gray_concrete", "Gray Concrete", 0x36393D),
		new Swatch("black_concrete", "Black Concrete", 0x080A0F),
		new Swatch("brown_concrete", "Brown Concrete", 0x603C20),
		new Swatch("red_concrete", "Red Concrete", 0x8E2121),
		new Swatch("orange_concrete", "Orange Concrete", 0xE06101),
		new Swatch("yellow_concrete", "Yellow Concrete", 0xF1AF15),
		new Swatch("lime_concrete", "Lime Concrete", 0x5EA818),
		new Swatch("green_concrete", "Green Concrete", 0x495B24),
		new Swatch("cyan_concrete", "Cyan Concrete", 0x157788),
		new Swatch("light_blue_concrete", "Light Blue Concrete", 0x2389C6),
		new Swatch("blue_concrete", "Blue Concrete", 0x2C2E8F),
		new Swatch("purple_concrete", "Purple Concrete", 0x64209C),
		new Swatch("magenta_concrete", "Magenta Concrete", 0xA9309F),
		new Swatch("pink_concrete", "Pink Concrete", 0xD5658E),
		new Swatch("white_terracotta", "White Terracotta", 0xD1B1A1),
		new Swatch("orange_terracotta", "Orange Terracotta", 0xA15325),
		new Swatch("red_terracotta", "Red Terracotta", 0x8F3D2E),
		new Swatch("brown_terracotta", "Brown Terracotta", 0x4D3323),
		new Swatch("obsidian", "Obsidian", 0x0F0B19),
		new Swatch("gold_block", "Block of Gold", 0xF6D03A),
		new Swatch("emerald_block", "Block of Emerald", 0x2BCB5B),
		new Swatch("diamond_block", "Block of Diamond", 0x62D6D2),
	};

	public static final int SIZE = SWATCHES.length;

	private BlockPalette() {
	}

	public static boolean valid(int idx) {
		return idx >= 0 && idx < SIZE;
	}

	public static int argb(int idx) {
		return valid(idx) ? SWATCHES[idx].argb() : 0xFFF4F1E6;
	}

	public static String name(int idx) {
		return valid(idx) ? SWATCHES[idx].name() : "Empty";
	}

	public static int indexOf(String id) {
		for (int i = 0; i < SIZE; i++) {
			if (SWATCHES[i].id().equals(id)) return i;
		}
		return -1;
	}

	public record Count(int index, int count) {
	}

	/** Shopping list: how many of each block a pixel array needs, sorted by count (desc), then palette order. */
	public static List<Count> counts(int[] pixels) {
		int[] c = new int[SIZE];
		for (int p : pixels) {
			if (valid(p)) c[p]++;
		}
		List<Count> out = new ArrayList<>();
		for (int i = 0; i < SIZE; i++) {
			if (c[i] > 0) out.add(new Count(i, c[i]));
		}
		out.sort(Comparator.comparingInt(Count::count).reversed().thenComparingInt(Count::index));
		return out;
	}

	public static int total(int[] pixels) {
		int n = 0;
		for (int p : pixels) if (valid(p)) n++;
		return n;
	}
}
