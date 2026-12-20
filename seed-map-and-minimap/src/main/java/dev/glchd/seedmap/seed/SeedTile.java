package dev.glchd.seedmap.seed;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * A square of seed-predicted terrain: N x N samples (plus a 1-sample border for shading), each covering
 * {@code step x step} blocks. step = 4 << lod (4 blocks is vanilla's native biome/noise-cell resolution).
 */
public final class SeedTile {
	public static final int N = 64;
	public static final int B = 1;
	public static final int M = N + 2 * B;
	public static final int FLAG_LAVA = 1;
	public static final int FLAG_BURIED = 2;
	public static final int FLAG_EMPTY = 4;
	public static final int FLAG_WATER = 8;

	public final int lod;
	public final int tx;
	public final int tz;
	public final int step;
	public final short[] floor = new short[M * M];
	public final byte[] depth = new byte[M * M];
	public final byte[] flags = new byte[M * M];
	public final byte[] biome = new byte[M * M];
	public String[] palette = new String[0];
	/** Pre-coloured interior pixels (N x N), ARGB, 0 = nothing. Filled by the colouring pass. */
	public volatile int[] terrainArgb;
	public volatile int[] biomeArgb;
	public volatile long lastUsed;

	public SeedTile(int lod, int tx, int tz) {
		this.lod = lod;
		this.tx = tx;
		this.tz = tz;
		this.step = stepOf(lod);
	}

	public static int stepOf(int lod) {
		return 4 << lod;
	}

	public int minBlockX() {
		return tx * N * step;
	}

	public int minBlockZ() {
		return tz * N * step;
	}

	public static int idx(int i, int j) {
		return (j + B) * M + (i + B);
	}

	public void write(OutputStream os) throws IOException {
		try (DataOutputStream out = new DataOutputStream(new GZIPOutputStream(os, 1 << 16))) {
			out.writeInt(0x53544C31); // "STL1"
			out.writeByte(lod);
			out.writeInt(tx);
			out.writeInt(tz);
			out.writeShort(palette.length);
			for (String s : palette) {
				out.writeUTF(s);
			}
			for (int i = 0; i < M * M; i++) {
				out.writeShort(floor[i]);
			}
			out.write(depth);
			out.write(flags);
			out.write(biome);
		}
	}

	public static SeedTile read(InputStream is) throws IOException {
		try (DataInputStream in = new DataInputStream(new GZIPInputStream(is, 1 << 16))) {
			if (in.readInt() != 0x53544C31) {
				throw new IOException("bad magic");
			}
			int lod = in.readByte();
			int tx = in.readInt();
			int tz = in.readInt();
			SeedTile t = new SeedTile(lod, tx, tz);
			int pn = in.readShort();
			t.palette = new String[pn];
			for (int i = 0; i < pn; i++) {
				t.palette[i] = in.readUTF();
			}
			for (int i = 0; i < M * M; i++) {
				t.floor[i] = in.readShort();
			}
			in.readFully(t.depth);
			in.readFully(t.flags);
			in.readFully(t.biome);
			return t;
		}
	}
}
