package dev.glchd.schematicbuilder.schem;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.LongArrayTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** Reads .litematic, Sponge .schem / .schematic and vanilla structure .nbt files, and writes .litematic. */
public final class SchematicIO {
	private SchematicIO() {
	}

	public static boolean supported(Path p) {
		String n = p.getFileName().toString().toLowerCase(Locale.ROOT);
		return n.endsWith(".litematic") || n.endsWith(".schem") || n.endsWith(".schematic") || n.endsWith(".nbt");
	}

	public static String baseName(Path p) {
		String n = p.getFileName().toString();
		int d = n.lastIndexOf('.');
		return d > 0 ? n.substring(0, d) : n;
	}

	public static Schematic load(Path file) throws IOException {
		CompoundTag root = NbtIo.readCompressed(file, NbtAccounter.unlimitedHeap());
		String n = file.getFileName().toString().toLowerCase(Locale.ROOT);
		if (n.endsWith(".litematic")) {
			return readLitematic(file, root);
		}
		if (n.endsWith(".nbt")) {
			return readStructure(file, root);
		}
		return readSponge(file, root);
	}

	// ============================================================================================ litematic
	private static int bits(int paletteSize) {
		return Math.max(2, 32 - Integer.numberOfLeadingZeros(Math.max(1, paletteSize - 1)));
	}

	private static int getPacked(long[] arr, int i, int bits) {
		long mask = (1L << bits) - 1L;
		long start = (long) i * bits;
		int sl = (int) (start >> 6);
		int el = (int) (((long) (i + 1) * bits - 1L) >> 6);
		int off = (int) (start & 63);
		if (sl == el) {
			return (int) ((arr[sl] >>> off) & mask);
		}
		int endOff = 64 - off;
		return (int) (((arr[sl] >>> off) | (arr[el] << endOff)) & mask);
	}

	private static void setPacked(long[] arr, int i, int bits, int value) {
		long mask = (1L << bits) - 1L;
		long start = (long) i * bits;
		int sl = (int) (start >> 6);
		int el = (int) (((long) (i + 1) * bits - 1L) >> 6);
		int off = (int) (start & 63);
		long v = value & mask;
		arr[sl] = arr[sl] & ~(mask << off) | (v << off);
		if (sl != el) {
			int endOff = 64 - off;
			int j1 = bits - endOff;
			arr[el] = arr[el] >>> j1 << j1 | (v >> endOff);
		}
	}

	private static int[] vec(CompoundTag t) {
		return new int[]{t.getIntOr("x", 0), t.getIntOr("y", 0), t.getIntOr("z", 0)};
	}

	public static Schematic readLitematic(Path file, CompoundTag root) {
		int dv = root.getIntOr("MinecraftDataVersion", 0);
		CompoundTag meta = root.getCompoundOrEmpty("Metadata");
		CompoundTag regions = root.getCompoundOrEmpty("Regions");
		List<String> unknown = new ArrayList<>();
		BlockResolver res = new BlockResolver(dv, unknown);
		int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
		int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
		for (String rn : regions.keySet()) {
			CompoundTag r = regions.getCompoundOrEmpty(rn);
			int[] pos = vec(r.getCompoundOrEmpty("Position"));
			int[] size = vec(r.getCompoundOrEmpty("Size"));
			for (int a = 0; a < 3; a++) {
				int lo = pos[a] + (size[a] < 0 ? size[a] + 1 : 0);
				int hi = lo + Math.abs(size[a]) - 1;
				if (a == 0) { minX = Math.min(minX, lo); maxX = Math.max(maxX, hi); }
				if (a == 1) { minY = Math.min(minY, lo); maxY = Math.max(maxY, hi); }
				if (a == 2) { minZ = Math.min(minZ, lo); maxZ = Math.max(maxZ, hi); }
			}
		}
		if (minX == Integer.MAX_VALUE) {
			throw new IllegalArgumentException("no regions in file");
		}
		int sx = maxX - minX + 1, sy = maxY - minY + 1, sz = maxZ - minZ + 1;
		List<BlockState> palette = new ArrayList<>();
		Map<BlockState, Integer> pIndex = new HashMap<>();
		palette.add(Blocks.AIR.defaultBlockState());
		pIndex.put(palette.getFirst(), 0);
		int[] data = new int[sx * sy * sz];
		for (String rn : regions.keySet()) {
			CompoundTag r = regions.getCompoundOrEmpty(rn);
			int[] pos = vec(r.getCompoundOrEmpty("Position"));
			int[] size = vec(r.getCompoundOrEmpty("Size"));
			int ox = pos[0] + (size[0] < 0 ? size[0] + 1 : 0) - minX;
			int oy = pos[1] + (size[1] < 0 ? size[1] + 1 : 0) - minY;
			int oz = pos[2] + (size[2] < 0 ? size[2] + 1 : 0) - minZ;
			int ax = Math.abs(size[0]), ay = Math.abs(size[1]), az = Math.abs(size[2]);
			ListTag pal = r.getListOrEmpty("BlockStatePalette");
			int[] map = new int[pal.size()];
			for (int i = 0; i < pal.size(); i++) {
				BlockState st = res.fromTag(pal.getCompoundOrEmpty(i));
				Integer idx = pIndex.get(st);
				if (idx == null) {
					idx = palette.size();
					palette.add(st);
					pIndex.put(st, idx);
				}
				map[i] = idx;
			}
			long[] arr = r.getLongArray("BlockStates").orElse(new long[0]);
			int bits = bits(pal.size());
			long need = ((long) ax * ay * az * bits + 63) / 64;
			if (arr.length < need || pal.isEmpty()) {
				continue;
			}
			for (int y = 0; y < ay; y++) {
				for (int z = 0; z < az; z++) {
					for (int x = 0; x < ax; x++) {
						int li = (y * az + z) * ax + x;
						int v = getPacked(arr, li, bits);
						int g = map[Math.min(v, map.length - 1)];
						if (g != 0) {
							data[((oy + y) * sz + (oz + z)) * sx + (ox + x)] = g;
						}
					}
				}
			}
		}
		String name = meta.getStringOr("Name", "");
		if (name.isBlank() || name.equals("Unnamed")) {
			name = baseName(file);
		}
		return new Schematic(name, meta.getStringOr("Author", ""), file, "Litematica", sx, sy, sz, palette.toArray(new BlockState[0]), data, unknown);
	}

	/** Writes a one-region .litematic (Version 7) that Litematica and this mod can both open. */
	public static void writeLitematic(Path file, String name, String author, int sx, int sy, int sz, BlockState[] blocks) throws IOException {
		List<BlockState> palette = new ArrayList<>();
		Map<BlockState, Integer> pIndex = new HashMap<>();
		palette.add(Blocks.AIR.defaultBlockState());
		pIndex.put(palette.getFirst(), 0);
		int[] idx = new int[blocks.length];
		int total = 0;
		for (int i = 0; i < blocks.length; i++) {
			BlockState st = blocks[i] == null ? Blocks.AIR.defaultBlockState() : blocks[i];
			Integer p = pIndex.get(st);
			if (p == null) {
				p = palette.size();
				palette.add(st);
				pIndex.put(st, p);
			}
			idx[i] = p;
			if (!st.isAir()) {
				total++;
			}
		}
		int bits = bits(palette.size());
		long[] arr = new long[(int) (((long) blocks.length * bits + 63) / 64)];
		for (int i = 0; i < idx.length; i++) {
			if (idx[i] != 0) {
				setPacked(arr, i, bits, idx[i]);
			}
		}
		ListTag pal = new ListTag();
		for (BlockState st : palette) {
			pal.add(BlockResolver.toTag(st));
		}
		CompoundTag region = new CompoundTag();
		region.put("Position", xyz(0, 0, 0));
		region.put("Size", xyz(sx, sy, sz));
		region.put("BlockStatePalette", pal);
		region.put("BlockStates", new LongArrayTag(arr));
		region.put("TileEntities", new ListTag());
		region.put("Entities", new ListTag());
		region.put("PendingBlockTicks", new ListTag());
		region.put("PendingFluidTicks", new ListTag());
		CompoundTag regions = new CompoundTag();
		regions.put(name, region);
		long now = System.currentTimeMillis();
		CompoundTag meta = new CompoundTag();
		meta.putString("Name", name);
		meta.putString("Author", author);
		meta.putString("Description", "");
		meta.putInt("RegionCount", 1);
		meta.putInt("TotalVolume", sx * sy * sz);
		meta.putInt("TotalBlocks", total);
		meta.putLong("TimeCreated", now);
		meta.putLong("TimeModified", now);
		meta.put("EnclosingSize", xyz(sx, sy, sz));
		CompoundTag root = new CompoundTag();
		root.putInt("Version", 7);
		root.putInt("SubVersion", 1);
		root.putInt("MinecraftDataVersion", BlockResolver.currentDataVersion());
		root.put("Metadata", meta);
		root.put("Regions", regions);
		Files.createDirectories(file.getParent());
		NbtIo.writeCompressed(root, file);
	}

	private static CompoundTag xyz(int x, int y, int z) {
		CompoundTag t = new CompoundTag();
		t.putInt("x", x);
		t.putInt("y", y);
		t.putInt("z", z);
		return t;
	}

	// ============================================================================================ sponge
	public static Schematic readSponge(Path file, CompoundTag root) {
		CompoundTag s = root.getCompound("Schematic").orElse(root);
		int version = s.getIntOr("Version", 2);
		int dv = s.getIntOr("DataVersion", 0);
		int sx = s.getShortOr("Width", (short) 0) & 0xFFFF;
		int sy = s.getShortOr("Height", (short) 0) & 0xFFFF;
		int sz = s.getShortOr("Length", (short) 0) & 0xFFFF;
		CompoundTag paletteTag;
		byte[] raw;
		if (version >= 3) {
			CompoundTag blocks = s.getCompoundOrEmpty("Blocks");
			paletteTag = blocks.getCompoundOrEmpty("Palette");
			raw = blocks.getByteArray("Data").orElse(new byte[0]);
		} else {
			paletteTag = s.getCompoundOrEmpty("Palette");
			raw = s.getByteArray("BlockData").orElse(new byte[0]);
		}
		if (sx == 0 || paletteTag.isEmpty()) {
			throw new IllegalArgumentException("not a Sponge schematic (old MCEdit .schematic files are not supported)");
		}
		List<String> unknown = new ArrayList<>();
		BlockResolver res = new BlockResolver(dv, unknown);
		int maxId = 0;
		for (String k : paletteTag.keySet()) {
			maxId = Math.max(maxId, paletteTag.getIntOr(k, 0));
		}
		BlockState[] byId = new BlockState[maxId + 1];
		for (String k : paletteTag.keySet()) {
			byId[paletteTag.getIntOr(k, 0)] = res.fromString(k);
		}
		List<BlockState> palette = new ArrayList<>();
		Map<BlockState, Integer> pIndex = new HashMap<>();
		palette.add(Blocks.AIR.defaultBlockState());
		pIndex.put(palette.getFirst(), 0);
		int[] map = new int[byId.length];
		for (int i = 0; i < byId.length; i++) {
			BlockState st = byId[i] == null ? Blocks.AIR.defaultBlockState() : byId[i];
			Integer p = pIndex.get(st);
			if (p == null) {
				p = palette.size();
				palette.add(st);
				pIndex.put(st, p);
			}
			map[i] = p;
		}
		int vol = sx * sy * sz;
		int[] data = new int[vol];
		int i = 0, pos = 0;
		while (i < vol && pos < raw.length) {
			int value = 0, shift = 0;
			byte b;
			do {
				b = raw[pos++];
				value |= (b & 0x7F) << shift;
				shift += 7;
			} while ((b & 0x80) != 0 && pos < raw.length);
			// Sponge order is (y * length + z) * width + x, same as ours
			data[i++] = value < map.length ? map[value] : 0;
		}
		CompoundTag meta = s.getCompoundOrEmpty("Metadata");
		String name = meta.getStringOr("Name", baseName(file));
		return new Schematic(name, meta.getStringOr("Author", ""), file, "Sponge v" + version, sx, sy, sz, palette.toArray(new BlockState[0]), data, unknown);
	}

	// ============================================================================================ vanilla structure
	public static Schematic readStructure(Path file, CompoundTag root) {
		int dv = root.getIntOr("DataVersion", 0);
		ListTag size = root.getListOrEmpty("size");
		int sx = size.getIntOr(0, 0), sy = size.getIntOr(1, 0), sz = size.getIntOr(2, 0);
		ListTag pal = root.getListOrEmpty("palette");
		if (pal.isEmpty()) {
			pal = root.getListOrEmpty("palettes").getListOrEmpty(0);
		}
		List<String> unknown = new ArrayList<>();
		BlockResolver res = new BlockResolver(dv, unknown);
		List<BlockState> palette = new ArrayList<>();
		Map<BlockState, Integer> pIndex = new HashMap<>();
		palette.add(Blocks.AIR.defaultBlockState());
		pIndex.put(palette.getFirst(), 0);
		int[] map = new int[pal.size()];
		for (int i = 0; i < pal.size(); i++) {
			BlockState st = res.fromTag(pal.getCompoundOrEmpty(i));
			Integer p = pIndex.get(st);
			if (p == null) {
				p = palette.size();
				palette.add(st);
				pIndex.put(st, p);
			}
			map[i] = p;
		}
		int[] data = new int[sx * sy * sz];
		ListTag blocks = root.getListOrEmpty("blocks");
		for (int i = 0; i < blocks.size(); i++) {
			CompoundTag b = blocks.getCompoundOrEmpty(i);
			ListTag p = b.getListOrEmpty("pos");
			int x = p.getIntOr(0, 0), y = p.getIntOr(1, 0), z = p.getIntOr(2, 0);
			int st = b.getIntOr("state", 0);
			if (x >= 0 && y >= 0 && z >= 0 && x < sx && y < sy && z < sz && st >= 0 && st < map.length) {
				data[(y * sz + z) * sx + x] = map[st];
			}
		}
		return new Schematic(baseName(file), root.getStringOr("author", ""), file, "Structure", sx, sy, sz, palette.toArray(new BlockState[0]), data, unknown);
	}

	@SuppressWarnings("unused")
	private static Tag unused() {
		return new IntArrayTag(new int[0]);
	}
}
