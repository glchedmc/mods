package dev.glchd.schematicbuilder.schem;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/**
 * A loaded schematic: one box of blocks (all regions merged), stored as a palette plus one palette index per position.
 * Index order is y, then z, then x: i = (y * sz + z) * sx + x.
 */
public final class Schematic {
	public final String name;
	public final String author;
	public final Path file;
	public final String format;
	public final int sx, sy, sz;
	public final BlockState[] palette;
	public final int[] data;
	/** Volume indexes of every non-air block, in index order. */
	public final int[] solid;
	public final Map<Block, Integer> blockCounts = new LinkedHashMap<>();
	public final List<String> unknownBlocks = new ArrayList<>();

	public Schematic(String name, String author, Path file, String format, int sx, int sy, int sz, BlockState[] palette, int[] data, List<String> unknown) {
		this.name = name;
		this.author = author;
		this.file = file;
		this.format = format;
		this.sx = sx;
		this.sy = sy;
		this.sz = sz;
		this.palette = palette;
		this.data = data;
		this.unknownBlocks.addAll(unknown);
		int n = 0;
		for (int v : data) {
			if (!palette[v].isAir()) {
				n++;
			}
		}
		solid = new int[n];
		int k = 0;
		for (int i = 0; i < data.length; i++) {
			BlockState st = palette[data[i]];
			if (!st.isAir()) {
				solid[k++] = i;
				blockCounts.merge(st.getBlock(), 1, Integer::sum);
			}
		}
	}

	public int volume() {
		return sx * sy * sz;
	}

	public int index(int x, int y, int z) {
		return (y * sz + z) * sx + x;
	}

	public BlockState get(int x, int y, int z) {
		return palette[data[index(x, y, z)]];
	}

	public int xOf(int i) {
		return i % sx;
	}

	public int zOf(int i) {
		return (i / sx) % sz;
	}

	public int yOf(int i) {
		return i / (sx * sz);
	}
}
