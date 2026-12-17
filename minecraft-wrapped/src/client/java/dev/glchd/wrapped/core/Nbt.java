package dev.glchd.wrapped.core;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPInputStream;

/**
 * A small, defensive NBT reader (level.dat, servers.dat). It needs nothing from Minecraft, so it also reads worlds from
 * other versions and runs in the plain-Java self-test. Gzip is detected automatically. Reads are capped in size and depth,
 * and big arrays are skipped (only their length is kept), so a broken or huge file throws an IOException instead of
 * eating memory or crashing the scan.
 */
public final class Nbt {
	public static final long MAX_BYTES = 48L << 20;
	private static final int MAX_DEPTH = 96;

	private Nbt() {
	}

	/** Reads the root compound of an NBT file (gzipped or not). */
	public static Map<String, Object> read(Path file) throws IOException {
		if (Files.size(file) > MAX_BYTES) {
			throw new IOException("NBT file too large");
		}
		try (InputStream raw = new BufferedInputStream(Files.newInputStream(file))) {
			raw.mark(4);
			int b1 = raw.read();
			int b2 = raw.read();
			raw.reset();
			InputStream in = (b1 == 0x1f && b2 == 0x8b) ? new GZIPInputStream(raw, 8192) : raw;
			DataInputStream data = new DataInputStream(new Limited(new BufferedInputStream(in), MAX_BYTES));
			int type = data.readUnsignedByte();
			if (type != 10) {
				throw new IOException("Root is not a compound (" + type + ")");
			}
			data.readUTF();
			return readCompound(data, 0);
		} catch (RuntimeException | StackOverflowError e) {
			throw new IOException("Malformed NBT: " + e, e);
		}
	}

	private static Map<String, Object> readCompound(DataInputStream in, int depth) throws IOException {
		if (depth > MAX_DEPTH) {
			throw new IOException("NBT too deep");
		}
		Map<String, Object> map = new LinkedHashMap<>();
		while (true) {
			int type = in.readUnsignedByte();
			if (type == 0) {
				return map;
			}
			String name = in.readUTF();
			map.put(name, readPayload(in, type, depth + 1));
		}
	}

	private static Object readPayload(DataInputStream in, int type, int depth) throws IOException {
		switch (type) {
			case 1: return in.readByte();
			case 2: return in.readShort();
			case 3: return in.readInt();
			case 4: return in.readLong();
			case 5: return in.readFloat();
			case 6: return in.readDouble();
			case 7: return skipArray(in, 1);
			case 8: return in.readUTF();
			case 9: {
				int et = in.readUnsignedByte();
				int n = in.readInt();
				if (n < 0 || n > 1_000_000) {
					throw new IOException("Bad list length " + n);
				}
				List<Object> list = new ArrayList<>(Math.min(n, 1024));
				for (int i = 0; i < n; i++) {
					list.add(readPayload(in, et, depth + 1));
				}
				return list;
			}
			case 10: return readCompound(in, depth);
			case 11: return skipArray(in, 4);
			case 12: return skipArray(in, 8);
			default: throw new IOException("Unknown NBT tag " + type);
		}
	}

	private static Integer skipArray(DataInputStream in, int elem) throws IOException {
		int n = in.readInt();
		if (n < 0) {
			throw new IOException("Bad array length");
		}
		long bytes = (long) n * elem;
		long skipped = 0;
		while (skipped < bytes) {
			int s = in.skipBytes((int) Math.min(Integer.MAX_VALUE, bytes - skipped));
			if (s <= 0) {
				in.readByte();
				s = 1;
			}
			skipped += s;
		}
		return n;
	}

	// ------------------------------------------------------------------------------------------ typed access helpers
	@SuppressWarnings("unchecked")
	public static Map<String, Object> compound(Map<String, Object> m, String key) {
		Object o = m == null ? null : m.get(key);
		return o instanceof Map ? (Map<String, Object>) o : null;
	}

	@SuppressWarnings("unchecked")
	public static List<Object> list(Map<String, Object> m, String key) {
		Object o = m == null ? null : m.get(key);
		return o instanceof List ? (List<Object>) o : null;
	}

	public static long num(Map<String, Object> m, String key, long def) {
		Object o = m == null ? null : m.get(key);
		return o instanceof Number n ? n.longValue() : def;
	}

	public static String str(Map<String, Object> m, String key) {
		Object o = m == null ? null : m.get(key);
		return o instanceof String s ? s : null;
	}

	/** Stops runaway reads of corrupted or decompression-bomb files. */
	private static final class Limited extends FilterInputStream {
		private long left;

		Limited(InputStream in, long max) {
			super(in);
			this.left = max;
		}

		@Override
		public int read() throws IOException {
			if (left <= 0) {
				throw new IOException("NBT read limit");
			}
			int b = super.read();
			if (b >= 0) {
				left--;
			}
			return b;
		}

		@Override
		public int read(byte[] b, int off, int len) throws IOException {
			if (left <= 0) {
				throw new IOException("NBT read limit");
			}
			int n = super.read(b, off, (int) Math.min(len, left));
			if (n > 0) {
				left -= n;
			}
			return n;
		}

		@Override
		public long skip(long n) throws IOException {
			long s = super.skip(Math.min(n, left));
			left -= Math.max(0, s);
			return s;
		}
	}
}
